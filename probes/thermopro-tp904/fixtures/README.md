# ThermoPro TP904 fixtures

Recorded frames that every TP904 decoder is tested against, described in `docs/research/`.

| File | Contents |
| --- | --- |
| `2026-12-23-login-trial.jsonl` | Trial (a) of [`docs/research/2026-12-23-tp904-login-trial.md`](../../../docs/research/2026-12-23-tp904-login-trial.md): both probes plugged in at room temperature, °C display. The `fff2` answers to the app's command sequence (`01`, `26`, `24` ×8, `23` ×2, `41`, `25`), then 138 temperature frames (`30`) over 228 s. 152 frames |
| `2026-12-23-power-cycle.jsonl` | The replay of the login alone after the TP904 was switched off and on, in the same research log: the login's answer (`01 02 0A 26 33`), then 160 temperature frames (`30`), one every 1.5 s over 240 s, both probes at room temperature. 161 frames |
| `advertisement-tp904.json` | The TP904's advertisement, each packet apart, in the format of [`../../thermomix-sensor/fixtures/README.md`](../../thermomix-sensor/fixtures/README.md) |
| `expected.json` | Values that key frames must decode to |

## Format

A session (`.jsonl`) holds one JSON object per line, as the Thermomix Sensor's do:
`{"t": 11.321, "char": "fff2", "hex": "…"}`, `t` in seconds from the connection, `char` the
characteristic's short form (`fff1`, `fff2`) since the TP904's carry no descriptor names.

**Every frame is cut to `command, length, payload, checksum`.** A raw notification is always
20 bytes, and the bytes after the checksum are left over from earlier frames. In these recordings,
those of the login's answer repeat bytes of the login written just before it. The driver's login
is documented in [`../README.md`](../README.md), but leftover bytes are noise, and a login
recorded from another TP904 must not enter the repository this way: the TP904's tests check that
every frame here ends at its checksum.

## What was removed

The writes (the driver's login is in [`../README.md`](../README.md)); times of day (replaced by
times from the connection); the bench's own events; the TP904's address.
