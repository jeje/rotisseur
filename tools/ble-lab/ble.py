"""BLE agent client: ble.py '<json>'  (e.g. ble.py '{"cmd":"scan","duration":20}')."""
import json
import socket
import sys

req = sys.argv[1]
json.loads(req)
with socket.create_connection(("127.0.0.1", 8765), timeout=300) as s:
    s.sendall(req.encode() + b"\n")
    buf = b""
    while not buf.endswith(b"\n"):
        chunk = s.recv(1 << 16)
        if not chunk:
            break
        buf += chunk
print(json.dumps(json.loads(buf), indent=1, ensure_ascii=False))
