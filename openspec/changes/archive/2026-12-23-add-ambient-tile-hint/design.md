# Design

## Context

The cook screen draws the ambient as a `WideTile` (`android/ui`, `components/Surfaces.kt`): a label
and its value on one line, the value going under the label with large text. The screen already
shows one sentence for one probe type, the C1 hint `no_cook_hint_thermomix_sensor`, chosen by the
driver key `thermomix-sensor`. `docs/UX.md` asks for exactly that: no brand in the app's own voice,
and a sentence that only makes sense for one probe type is a string keyed by its driver key.

The core's `Capability` list says which values a probe gives, not how they behave, and the app does
not read it. Pull request 30 (TP904) adds a capability to it in parallel.

## Goals / Non-Goals

**Goals:**

- The hint tested where the screen is: in the cook screen's screenshot tests, in both languages and
  both themes, and for a probe without the hint.
- The probe's property checked where it is established: on every recorded fixture.

**Non-Goals:**

- A hint on the specimen sheet (`CookSheet`), which shows components, not a probe.
- Any change to the ambient's colour or tone: the hint follows the tile, the value keeps its own.

## Decisions

- **A string keyed by the driver key, not a driver declaration.** The cook screen shows the hint
  when the driver key is the Thermomix Sensor's, as it does the C1 hint. Rejected: a statement in
  the driver contract (a flag on the driver or a new capability), which would carry one sentence
  for one probe through the trait, UniFFI and the C ABI, and meet pull request 30 in the same
  files. Should a second probe share the property, the statement moves into the core then.
- **A supporting line on the wide tile.** `WideTile` takes an optional supporting text, drawn under
  the label and the value across the tile's width, in the caption style and the secondary text
  colour, as Material 3's supporting text. It stays in the secondary colour when the values are
  dimmed: it describes the probe, not the reading. Rejected: an info icon opening a dialog or a
  tooltip, one more gesture for a sentence that fits on one line; a line outside the tile, which
  would read as about the whole screen.
- **The wording.** "The probe never reports it below the core." / « La sonde ne la donne jamais
  sous le cœur. » It says what the probe does, not that the value is wrong, and "it" reads as the
  ambient right above it. "The probe" rather than the brand, per `docs/UX.md`.
- **The property tested on the fixtures.** A test in the driver's fixture suite decodes every frame
  of the three recordings and checks that no reading has its ambient below its core, and that the
  recording out of the charger's reach has readings where they are equal.

## Risks / Trade-offs

- [Every cook screen reference screenshot with the Thermomix Sensor changes] → the references are
  re-rendered by CI on Linux and fetched with `just ui-references`, as for any change to the
  screen.
- [A future recording could show an ambient below the core] → the fixture test fails, and the
  hint and `docs/PROTOCOL.md` § 4.1 are revisited together.
- [Large text makes the hint wrap to two lines] → accepted: the tile grows; nothing is cut.
