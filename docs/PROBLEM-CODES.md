# Problem codes

The short codes that Rotisseur shows when something keeps going wrong between a probe and the
device that follows it. The app shows them on the cook screen ("Incomplete data · F1", `docs/UX.md`
D12) and the gateway publishes them as its `incomplete_data` entity. Both read them from the core
(`core/domain/src/frame_problems.rs`), so they mean the same everywhere.

A code never changes meaning. A new kind of problem gets a new code; a code that falls out of use
is not given to another problem.

## Frame problems

A frame problem is reported once a probe's driver has rejected three frames in a row of one
content. Each content is counted apart, and a new connection neither clears the problem nor resets
the count: only a frame of that content that the driver accepts clears it. Frames of a
characteristic the driver does not decode never count.

Its text reads the code, the content and the count of frames rejected in a row:
`F1 · status · 122`. The text is the same in every language, and holds no device address, serial
or name, so it can be pasted in an issue as it is.

| Code | The driver rejected the frame because | Likely cause |
| --- | --- | --- |
| F1 | Its length is not the one the format expects | The frame arrived cut short: a link that carries fewer bytes than the frame, such as a Bluetooth connection left at its default MTU |
| F2 | Its checksum does not match its bytes | The frame arrived damaged, or the probe's firmware changed the format |

The latest rejected frame names the code: two cut frames, then a damaged one, read
`F2 · status · 3`.

## Contents

| Content | What its frames carry | What the person misses while they are rejected |
| --- | --- | --- |
| `temperatures` | The core and ambient readings | The temperatures, missing or late |
| `status` | The cook's state, remaining and elapsed times, and the probe's signal | The remaining time, the elapsed time and the probe's signal |
| `setup` | The target the cook was set to | The target, missing or late |
| `battery` | The battery, and for the Thermomix Sensor whether the probe is in its charger | The battery, and the probe's return to its charger |

Which characteristic carries which content is each driver's to say (`Driver::frame_content`); the
Thermomix Sensor's are listed in [`PROTOCOL.md`](PROTOCOL.md) § 3.

## Reporting one

Copy the code from the app's sheet, or read the gateway's `incomplete_data` entity, and open an
issue with it, the probe type and what was going on. Never add the probe's address, its serial,
or anything else that identifies a device or a home.
