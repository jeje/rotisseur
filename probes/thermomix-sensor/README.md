# Thermomix Sensor

The probe's protocol is described in [`docs/PROTOCOL.md`](../../docs/PROTOCOL.md). Its driver,
the only implementation of that protocol, is the Rust crate in
[`core/drivers/thermomix-sensor/`](../../core/drivers/thermomix-sensor/): every client runs it
(decision [0002](../../docs/decisions/0002-core-technology.md)).

[`fixtures/`](fixtures/) holds the recorded frames the driver is tested against, with the
expected values of key frames.
