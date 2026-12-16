#!/bin/zsh
# Read-only poll of characteristics that do not notify, every 5 s, appended to poll.jsonl.
# 25 ProbeLogState, 37 ProbeCookSetup, 40 ProbeTempHistory, 66 EstimatorCookSetup, 50 StatusCmd
cd "${0:A:h}" || exit 1
while true; do
  for h in 25 37 40 66 50; do
    python3 -I ble.py "{\"cmd\":\"read\",\"char\":$h}" 2>/dev/null | python3 -I -c '
import json,sys,time
try:
    d=json.load(sys.stdin)
except Exception:
    sys.exit()
d.setdefault("t", time.time())
print(json.dumps(d))' >> poll.jsonl
  done
  sleep 5
done
