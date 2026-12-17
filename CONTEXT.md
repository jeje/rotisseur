# Glossary

The words Rotisseur uses, in code, specs and docs. One meaning each.

| Term | Meaning |
| --- | --- |
| Ambient (probe) | Temperature at the probe's ceramic end. Lags far behind the oven: never call it the oven temperature |
| Approximate display | "About 45 min", rounded to 5 minutes, shown while the charger's estimates still move by more than 2 minutes |
| Capability | A value a driver declares its probe provides (ambient, target, remaining time…). Declared only once its scale is established |
| Change | An OpenSpec proposal under `openspec/changes/`: why, spec deltas, design, tasks |
| Channel | One temperature of a probe, by kind: core, ambient, food or oven air, in °C, with the time it was received |
| Charger | The probe's base. It charges the probe and relays its readings over Bluetooth. Rotisseur connects to the charger, never to the probe |
| Client | A device connected to the charger: a Thermomix, a phone, a gateway |
| Cook | From the target being set to the cook being reset |
| Cook state | Idle, target set, cooking, target reached, resting, ended, or unknown |
| Core | Temperature of the probe's internal sensor, inside the food |
| Direct mode | The app connects to the charger over Bluetooth and decodes frames itself |
| Docked | The probe is back in its charger. The charger then closes the link, about 5.5 s later |
| Driver | The probe-specific part of the core: discovery filter, connection script, decoding |
| Elapsed cooking time | Time since the cook entered the cooking state |
| Estimate | Remaining time computed by the charger, about every 32 s |
| Estimating | What clients show while cooking before the first estimate: never a number |
| Fixture | Recorded frames, cleaned of identifiers, with expected values for key frames, in `probes/<probe>/fixtures/` |
| Frame | One value of one characteristic, notified or read |
| Gateway | An ESP32 running ESPHome with the Rotisseur component. It is the charger's client and shares values with everyone |
| Gateway mode | The app receives values from a gateway and decodes nothing |
| Precise display | Minutes and seconds, counting down and smoothing small corrections, once estimates have settled |
| Probe | The thermometer in the food |
| Remaining time | What clients show of a cook: estimating, approximate display, precise display, done, or nothing. `RemainingTime` in the core |
| Session | One connection to a charger, in a driver: frames in, snapshot out |
| Slot | One of the charger's two simultaneous client connections |
| Snapshot | The latest values known for one probe: channels, cook status, battery, signal, docked |
| Source | Where the app gets values: Bluetooth (direct mode), event stream or MQTT (gateway mode) |
| Spec | What Rotisseur does today, under `openspec/specs/`, as requirements with scenarios |
| Spike | A short, time-boxed experiment that answers a technical question. Its output is a decision; its code is thrown away |
| Target | The core temperature at which the cook is done, set on the Thermomix |
| Thermomix | The kitchen appliance that sets up and drives a Sensor cook |
