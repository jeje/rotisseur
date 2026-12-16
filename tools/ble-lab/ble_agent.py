"""READ-ONLY BLE agent, driven over JSON on 127.0.0.1:8765.

Launched by the "Sensor BLE" app, which carries NSBluetoothAlwaysUsageDescription.
No characteristic write command: only scan, connect, read and subscribe to
notifications (the standard CCCD descriptor write).

One request = one JSON line {"cmd": ...}, one response = one JSON line.
"""
import asyncio
import json
import os
import sys
import time
import traceback

from bleak import BleakClient, BleakScanner

HOST, PORT = "127.0.0.1", 8765
HERE = os.path.dirname(os.path.abspath(__file__))
NOTIF_LOG = os.path.join(HERE, "notifications.jsonl")
ADV_LOG = os.path.join(HERE, "adverts.jsonl")
AGENT_LOG = os.path.join(HERE, "agent.log")

state = {"client": None, "address": None, "subscribed": [], "notifs": [], "disconnected_at": None}


def log(msg: str) -> None:
    line = f"{time.strftime('%H:%M:%S')} {msg}"
    print(line, flush=True)
    with open(AGENT_LOG, "a") as f:
        f.write(line + "\n")


def ascii_guess(b: bytes) -> str | None:
    try:
        s = b.decode("utf-8")
    except UnicodeDecodeError:
        return None
    return s if s and all(c.isprintable() or c in "\r\n\t" for c in s) else None


async def cmd_scan(req):
    duration = float(req.get("duration", 15))
    label = req.get("label", "")
    devices: dict[str, dict] = {}
    advf = open(ADV_LOG, "a")

    def cb(device, adv):
        now = time.time()
        d = devices.setdefault(device.address, {
            "address": device.address, "names": set(), "rssi": [], "service_uuids": set(),
            "manufacturer_data": {}, "service_data": {}, "tx_power": None, "count": 0})
        d["count"] += 1
        for n in (adv.local_name, device.name):
            if n:
                d["names"].add(n)
        d["rssi"].append(adv.rssi)
        d["service_uuids"].update(adv.service_uuids or [])
        mfr = {f"0x{cid:04X}": data.hex() for cid, data in (adv.manufacturer_data or {}).items()}
        sd = {u: data.hex() for u, data in (adv.service_data or {}).items()}
        for k, v in mfr.items():
            d["manufacturer_data"].setdefault(k, set()).add(v)
        for k, v in sd.items():
            d["service_data"].setdefault(k, set()).add(v)
        if adv.tx_power is not None:
            d["tx_power"] = adv.tx_power
        advf.write(json.dumps({"t": now, "label": label, "addr": device.address, "name": adv.local_name,
                               "rssi": adv.rssi, "svc": adv.service_uuids, "mfr": mfr, "sdata": sd}) + "\n")

    try:
        async with BleakScanner(detection_callback=cb):
            await asyncio.sleep(duration)
    finally:
        advf.close()

    rows = []
    for d in devices.values():
        r = sorted(d["rssi"])
        rows.append({
            "address": d["address"], "names": sorted(d["names"]), "rssi_max": r[-1], "rssi_med": r[len(r) // 2],
            "count": d["count"], "service_uuids": sorted(d["service_uuids"]),
            "manufacturer_data": {k: sorted(v) for k, v in d["manufacturer_data"].items()},
            "service_data": {k: sorted(v) for k, v in d["service_data"].items()}, "tx_power": d["tx_power"]})
    rows.sort(key=lambda x: x["rssi_max"], reverse=True)
    return {"label": label, "duration": duration, "n": len(rows), "devices": rows[: int(req.get("top", 30))]}


def on_disconnect(_client):
    state["disconnected_at"] = time.time()
    log(f"DISCONNECTED from {state['address']}")


async def cmd_connect(req):
    if state["client"] and state["client"].is_connected:
        return {"error": f"already connected to {state['address']}"}
    address = req["address"]
    client = BleakClient(address, disconnected_callback=on_disconnect, timeout=float(req.get("timeout", 20)))
    await client.connect()
    state.update(client=client, address=address, subscribed=[], disconnected_at=None)
    log(f"connected to {address}, MTU={client.mtu_size}")
    return {"connected": True, "address": address, "mtu": client.mtu_size, "services": services_tree(client)}


def services_tree(client):
    out = []
    for s in client.services:
        out.append({
            "uuid": s.uuid, "handle": s.handle, "description": s.description,
            "characteristics": [{
                "uuid": c.uuid, "handle": c.handle, "description": c.description, "properties": c.properties,
                "descriptors": [{"uuid": d.uuid, "handle": d.handle, "description": d.description} for d in c.descriptors],
            } for c in s.characteristics],
        })
    return out


def need_client():
    c = state["client"]
    if not c or not c.is_connected:
        raise RuntimeError("not connected")
    return c


async def cmd_read_all(req):
    c = need_client()
    out = []
    for s in c.services:
        for ch in s.characteristics:
            item = {"service": s.uuid, "uuid": ch.uuid, "handle": ch.handle, "properties": ch.properties}
            if "read" in ch.properties:
                try:
                    v = bytes(await c.read_gatt_char(ch))
                    item.update(hex=v.hex(), len=len(v), ascii=ascii_guess(v))
                except Exception as e:  # noqa: BLE001
                    item["error"] = repr(e)
            descs = []
            for d in ch.descriptors:
                if d.uuid.startswith("00002902"):  # CCCD: not worth reading
                    continue
                try:
                    v = bytes(await c.read_gatt_descriptor(d.handle))
                    descs.append({"uuid": d.uuid, "handle": d.handle, "hex": v.hex(), "ascii": ascii_guess(v)})
                except Exception as e:  # noqa: BLE001
                    descs.append({"uuid": d.uuid, "handle": d.handle, "error": repr(e)})
            if descs:
                item["descriptors"] = descs
            out.append(item)
    return {"reads": out}


async def cmd_read(req):
    c = need_client()
    target = req["char"]
    v = bytes(await c.read_gatt_char(int(target) if str(target).isdigit() else target))
    return {"char": target, "hex": v.hex(), "len": len(v), "ascii": ascii_guess(v), "t": time.time()}


async def cmd_subscribe(req):
    c = need_client()
    wanted = req.get("chars", "all")
    done = []
    for s in c.services:
        for ch in s.characteristics:
            if not ({"notify", "indicate"} & set(ch.properties)):
                continue
            if wanted != "all" and ch.uuid not in wanted and str(ch.handle) not in map(str, wanted):
                continue
            if ch.handle in [x["handle"] for x in state["subscribed"]]:
                continue

            def handler(sender, data, _uuid=ch.uuid, _h=ch.handle):
                rec = {"t": time.time(), "handle": _h, "uuid": _uuid, "hex": bytes(data).hex()}
                state["notifs"].append(rec)
                del state["notifs"][:-5000]
                with open(NOTIF_LOG, "a") as f:
                    f.write(json.dumps(rec) + "\n")

            await c.start_notify(ch, handler)
            state["subscribed"].append({"uuid": ch.uuid, "handle": ch.handle})
            done.append({"uuid": ch.uuid, "handle": ch.handle})
    log(f"subscribed to {done}")
    return {"subscribed": done}


async def cmd_tail(req):
    n = int(req.get("n", 20))
    return {"notifs": state["notifs"][-n:], "total": len(state["notifs"])}


async def cmd_disconnect(req):
    c = state["client"]
    if c:
        await c.disconnect()
    state.update(client=None, subscribed=[])
    return {"disconnected": True}


async def cmd_status(req):
    c = state["client"]
    return {"address": state["address"], "connected": bool(c and c.is_connected),
            "subscribed": state["subscribed"], "notifs": len(state["notifs"]),
            "disconnected_at": state["disconnected_at"]}


async def cmd_ping(req):
    return {"pong": True, "pid": os.getpid()}


COMMANDS = {f.__name__[4:]: f for f in [cmd_scan, cmd_connect, cmd_read_all, cmd_read, cmd_subscribe,
                                        cmd_tail, cmd_disconnect, cmd_status, cmd_ping]}
LOCK = asyncio.Lock()


async def handle(reader, writer):
    try:
        line = await reader.readline()
        req = json.loads(line)
        fn = COMMANDS.get(req.get("cmd"))
        if not fn:
            resp = {"error": f"unknown command, known: {sorted(COMMANDS)}"}
        else:
            async with LOCK:
                log(f"→ {req}")
                try:
                    resp = await fn(req)
                except Exception as e:  # noqa: BLE001
                    resp = {"error": repr(e), "trace": traceback.format_exc()[-1500:]}
        writer.write((json.dumps(resp) + "\n").encode())
        await writer.drain()
    finally:
        writer.close()


async def main():
    server = await asyncio.start_server(handle, HOST, PORT, limit=1 << 20)
    log(f"BLE agent ready on {HOST}:{PORT} (pid {os.getpid()}, python {sys.version.split()[0]})")
    # Trigger the Bluetooth permission right away (the macOS prompt appears here).
    try:
        async with BleakScanner():
            await asyncio.sleep(1)
        log("Bluetooth available")
    except Exception as e:  # noqa: BLE001
        log(f"Bluetooth UNAVAILABLE: {e!r}")
    async with server:
        await server.serve_forever()


if __name__ == "__main__":
    asyncio.run(main())
