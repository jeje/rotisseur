# Mac BLE bench (read-only)

A Python agent (`bleak`) that scans, connects, reads and subscribes. It has **no
characteristic write command**. It is driven over JSON on `127.0.0.1:8765`.

## Why a small app

macOS only grants Bluetooth to processes whose **responsible app** carries the
`NSBluetoothAlwaysUsageDescription` key. Warp and Terminal.app do not: the script is killed
without any prompt (SIGABRT). The "Sensor BLE" app (`app/main.swift`) carries the key and
launches the agent; macOS asks for permission once.

## Build and launch

```bash
LAB="$(git rev-parse --show-toplevel)/tools/ble-lab"
A=$LAB/app/SensorBLE.app
mkdir -p "$A/Contents/MacOS"
swiftc -O -o "$A/Contents/MacOS/SensorBLE" "$LAB/app/main.swift"
# Info.plist: CFBundleIdentifier local.rotisseur.blelab, CFBundleExecutable SensorBLE,
# CFBundlePackageType APPL, LSUIElement true, NSBluetoothAlwaysUsageDescription,
# and SensorAgentDir = the folder that holds ble_agent.py.
codesign --force --sign - "$A"
open "$A" --args "$LAB"     # the argument overrides SensorAgentDir
```

The agent writes `agent.log`, `agent.stderr`, `notifications.jsonl` and `adverts.jsonl` next
to `ble_agent.py`. Keep raw captures outside the repository: they contain device identifiers.

## Commands

```bash
python3 -I ble.py '{"cmd":"ping"}'
python3 -I ble.py '{"cmd":"scan","duration":20,"label":"test","top":30}'
python3 -I ble.py '{"cmd":"connect","address":"<macOS UUID of \"TM Sensor\">"}'
python3 -I ble.py '{"cmd":"read_all"}'
python3 -I ble.py '{"cmd":"subscribe","chars":"all"}'   # or a list of UUIDs or handles
python3 -I ble.py '{"cmd":"read","char":37}'
python3 -I ble.py '{"cmd":"tail","n":50}'
python3 -I ble.py '{"cmd":"status"}'
python3 -I ble.py '{"cmd":"disconnect"}'
./poll.sh    # reads the non-notifying characteristics every 5 s into poll.jsonl
```

On macOS the address is a CoreBluetooth UUID, not the MAC address.
