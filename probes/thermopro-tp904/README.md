# ThermoPro TP904

A wireless thermometer with two wired probes, the second probe family of stage 5
([`docs/ROADMAP.md`](../../docs/ROADMAP.md)). It has **no driver yet**: its folder holds what the
discovery filters are already tested against, so that no driver claims it by mistake.

[`fixtures/advertisement-tp904.json`](fixtures/advertisement-tp904.json) is its advertisement,
with each packet apart, in the format of the Thermomix Sensor fixtures
([`../thermomix-sensor/fixtures/README.md`](../thermomix-sensor/fixtures/README.md)). Evidence:
[`docs/research/2026-12-17-advertising.md`](../../docs/research/2026-12-17-advertising.md).

| Field | Packet | Value | Status |
| --- | --- | --- | --- |
| Address type | | **random static** (type 1), **fixed**: unchanged after a power cycle. The address itself is not reproduced | established |
| Local name | advertising | `TP904` | established |
| Transmit power | advertising | 0 | established |
| Advertised service UUID | scan response | `1086fff0-3343-4817-8bb2-b32206336ce8` | established |
| Manufacturer data, service data | | none | established |
| Measurements in the advertisement | | **none**: identical with no probe, one or two plugged in; reading a temperature requires a connection | established |

Its driver will recognise it by its exact name, which the advertising packet carries: the service
travels in the scan response, which passive scanners never receive.
