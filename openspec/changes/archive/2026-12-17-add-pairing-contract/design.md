# Design

## Context

See `proposal.md` for the motivation. Today `Driver::claims()` is code run over an
`Advertisement` that holds a local name, services and manufacturer data, with no notion of which
packet each came from. `claimant()` in `core/rotisseur` returns the one driver that claims an
advertisement. The advertisement fixtures merge both packets into one object.

What the three scanners receive, measured on 2026-12-17:

| Scanner | Packets it sees | Filter it can apply before Rotisseur code runs |
| --- | --- | --- |
| Android scan, companion device dialog (active) | advertising packet and scan response, merged | system scan filters: each one an AND of its fields, any of them matches |
| ESPHome Bluetooth proxies (passive, as Home Assistant sets them), and the gateway on a board shared with one | advertising packet only | none worth having: every packet reaches the component |
| macOS bench (active) | both, merged | none needed |

The two probes the design is checked against:

| Probe | Advertising packet | Scan response | Address |
| --- | --- | --- | --- |
| Thermomix Sensor | service, manufacturer data | local name | public, fixed |
| ThermoPro TP904 | local name, transmit power | service | random static, survives a power cycle |

## Goals / Non-Goals

**Goals:**

- One discovery filter per driver, readable by the core evaluator and translatable by a client into
  its system scan filters without code specific to a probe.
- Every client lists the same probes, whatever packets its scanner receives.

**Non-Goals:**

- Writing the Android or ESPHome side: those changes consume the filter.
- A general Bluetooth advertisement matcher: the vocabulary grows only when a driver needs it.

## Decisions

### A list of rules, each a set of conditions

A discovery filter is a non-empty list of rules; the probe is recognised when any rule matches. A
rule is a non-empty set of conditions that must all hold. Two conditions exist: an exact local
name, and an advertised service UUID. A rule holds at most one of each, since an Android scan
filter holds one name and one service UUID.

One rule maps to one Android scan filter, and to one companion device filter wrapping it; the
system already treats a list of either as "any of them". The core evaluator applies the same
rules, so the system filter and the core cannot disagree on what a rule means.

Alternatives considered:

- *Keep `claims()` as code and add a declarative filter next to it*: two sources of truth that
  drift. `claims()` leaves the trait; the evaluator lives in `rotisseur-driver`.
- *Free-form predicates* (regular expressions, masks on any field): companion device filters
  accept a name pattern, Android scan filters do not, and the gateway does not need one. Not
  translatable everywhere, so not offered.

### Exact names, never prefixes

The TP904 is recognised by the name `TP904`; a sibling model gets its own rule once its
advertisement is recorded. Android scan filters only match a whole name, and a prefix such as
`TP90` would claim models whose protocol nobody has checked. An unknown model is then simply not
listed, which fails safe.

### The packet distinction lives in fixtures, not in the filter

Android and companion device scans merge both packets, so a condition "in the advertising packet"
could not be translated. Instead the filter stays packet-blind and one invariant is tested: every
filter recognises its probe from the advertising packet alone. A passive scanner then lists what
an active one lists.

The fixture format records each packet:

```json
{
  "advertising": { "service_uuids": ["…"], "manufacturer_data": { "0x086E": "…" } },
  "scan_response": { "name": "…" },
  "note": "…"
}
```

The testkit gives a test either the advertising packet alone or both packets merged (names from
whichever packet holds one, services and manufacturer data joined). Unknown fields are still
rejected.

### The gateway translates nothing

The ESPHome component hands every advertising packet it receives to `claimant()` through the C
ABI and follows the device that comes back. The Android app translates the filter for the system
dialog, then still asks `claimant()` about the device the person picked: the system filter narrows
the list, the core decides.

### Driver key, distinct from the display name

The key is a `&'static str` in kebab-case, equal to the driver's folder under `probes/`
(`thermomix-sensor`). `name()` stays the display name and may change; the key may not. A test
holds the list of every key ever given: adding a driver means adding its key there on purpose.
Removing or renaming a driver fails the test until its key is moved to the retired keys, which
no driver may take again.

### The address is the device identity

A saved probe is its driver key, its address and its address type, stored by the client
(`probe-pairing` in `add-android-direct-mode`). The core contract gains no device identifier:

- both probes keep a fixed address, and the companion device manager follows a Bluetooth Low
  Energy device by its address;
- an address that rotates can only be resolved after bonding, which stays forbidden.

A random static address may change after a factory reset: the person pairs the probe again. A
probe whose address rotates brings its own identity through its own change.

### "Discovery filter" stays the only term

`CONTEXT.md` already defines a driver by its discovery filter. "Scan filter" names the platform
object a client builds from it, never the driver's declaration.

## Risks / Trade-offs

- [A future probe can only be told apart by its manufacturer data or service data] → its driver's
  change adds that condition kind, to the evaluator and to each client's translation.
- [A firmware update renames a probe] → it stops being listed, nothing worse; a new recorded
  advertisement adds the name as another rule.
- [Filters overlap once more drivers exist] → the overlap test runs every filter over every
  recorded advertisement in `probes/*/fixtures/`.
- [The breaking API change] → no client consumes the core yet; only the repository's own tests
  move.
- [The TP904 fixture carries something personal] → it enters `probes/` only after maintainer
  review, with no address and no identifier; the address type is recorded in the research log,
  never the address.
