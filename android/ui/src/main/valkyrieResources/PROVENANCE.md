# Icon provenance

The SVG files here are icons from [Lucide](https://github.com/lucide-icons/lucide), release 1.94.0
(tag commit `4efd7845f98665cbc764c055fa90f3ac526ffc90`), taken from the release's
`lucide-icons-1.94.0.zip` (SHA-256
`2a80d8b60eb70fb62990c8fe4d36252b793df57ebf7a22da5516aba4ea057c05`). Their licence is in
[`../assets/licenses/Lucide-LICENSE.txt`](../assets/licenses/Lucide-LICENSE.txt), and `NOTICE`
names them.

One edit: the stroke width is 1.8 instead of 2, as `docs/UX.md` sets it. Each file is the
upstream one passed through:

```bash
sed 's/stroke-width="2"/stroke-width="1.8"/'
```

The Valkyrie Gradle plugin turns them into Compose vectors at build time, as
`RotisseurIcons.<Name>` in `org.rotisseur.ui.icons`. To add an icon, take it from the same release
with the same edit, and list it here.

Icons: battery-charging, battery-exclamation-point, battery-full, bell, bell-ring, bluetooth,
bluetooth-off, bluetooth-searching, check, chevron-left, chevron-right, circle-check,
ellipsis-vertical, flag, link-off, lock, map-pin-off, rotate-cw, router, search, settings,
shield-check, signal, signal-high, signal-low, signal-medium, signal-zero, thermometer,
triangle-exclamation-point, wifi, wifi-off.

## Probe illustrations

`probe-thermomix-sensor.svg` and `probe-generic.svg` are not Lucide's: they are original line
drawings made for Rotisseur, in Lucide's style (24 px grid, 1.8 stroke, round caps and joins), with
no logo, brand or generated image. Each driver key has one, and a key without one gets the generic
probe; `probeIllustration` in `org.rotisseur.ui.wizard` maps the keys. They come under the
repository's licence.

Illustrations: probe-generic (the same slanted probe, with its signal), probe-thermomix-sensor (its
upright charger, with the probe slanted beside it). Both draw the probe alike: a filled handle on
a needle, at the same slant.

`charger.svg` and `probe.svg` are original too, under the same terms: the cook screen's top bar
puts one before the signal of each link. `charger` is the upright charger of
probe-thermomix-sensor, centred on the grid; `probe` is the slanted probe both illustrations draw,
grown to the grid's height, with a wider handle so that it reads at 20 dp.
