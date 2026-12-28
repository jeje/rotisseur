# Design

## Context

The gateway's C++ component relays each frame from ESP-IDF's GATT client to the core
(`rotisseur_gateway_on_frame`), for notifications and for the reads of its connection script
alike. It logs under the tag `rotisseur`, and none of its lines so far is at `DEBUG`. The device
it is added to keeps its own `logger:`, whose level defaults to `DEBUG`; on the reference board
the serial port is off, and the log reaches `esphome logs` over the native API.

The core is tested on the host against recorded fixtures; the C++ component is only compiled, for
each supported chip, and checked on a board.

## Goals / Non-Goals

**Goals:**

- A line that can be compared byte for byte with a fixture, without any knowledge the gateway
  lacks.
- No log, and next to no cost, unless the device asks for it.

**Non-Goals:**

- A log in the core, or a C function for it: the core has no logger, and a log is the device's
  concern.

## Decisions

- **Logged in the component, before the core.** The line is written in the component's frame
  handler, next to the call to the core, so that every frame it relays shows, the ones the core
  drops included. The alternative, a line written once the core has accepted the frame, would hide
  exactly the frames worth looking at.
- **The characteristic by the first 8 hex digits of its UUID.** `docs/PROTOCOL.md` names each
  characteristic by its name and those digits, and the component knows only UUIDs, held least
  significant byte first as ESP-IDF gives them. Naming it by the driver's name, as fixtures do,
  would need either a copy of the driver's name table in C++, which would drift, or a new C
  function and a name on the driver contract, for a line read by people.
- **ESPHome's hex logging macro, `ESP_LOGD_HEX`.** It formats into a buffer on the stack, sized at
  compile time, and the whole call compiles out when the level is above `DEBUG`. The alternative,
  formatting into a `std::string`, allocates on the heap for each frame, about three times every
  two seconds.
- **At most 64 bytes shown.** The stack buffer takes three characters per byte; 64 bytes is about
  twice the longest frame the driver expects, 31 bytes, so that a longer frame still shows whole,
  and the macro marks a longer one as cut.
- **Off by default, turned on per probe by `dump_frames`.** The maintainer chose off by default,
  as the app's own frame log is. The form is ESPHome's: `rs485_frame` takes `dump_frames`, off
  by default, and logs its frames at `DEBUG` when it is on; `usb_uart` channels take `debug` the
  same way. The probe's configuration lines show `Dump frames: YES` or `NO`, as `rs485_frame`'s
  do, so a silent log says whether it is off. The package reads a substitution,
  `rotisseur_dump_frames`, like the probe's address, since a device sets nothing else in the
  package's blocks. Two alternatives were set aside. `ESP_LOGV` would need the device's whole
  logger at `VERBOSE`, since a tag's level in `logs:` cannot rise above the logger's own, and
  every component would then flood the log. A compile-time flag would need a clone of the
  component, where a key works from the released package.

## Risks / Trade-offs

- [Log volume: about three lines every two seconds while the probe is connected] → Only once
  `dump_frames` is on, and at `DEBUG`; the package header and the README say how to turn it on.
- [Time spent formatting in the Bluetooth callback] → Bounded by the 64-byte cap, on the stack,
  and only when `dump_frames` is on and the level lets the line through; off, it costs a test of
  one flag.
- [A frame longer than 64 bytes would show cut] → No characteristic the driver uses sends one;
  the length in the line still says how long it was.

## Migration Plan

None: the next `esphome-N` release carries the key, off, and a device that wants the log turns
it on at its next update.
