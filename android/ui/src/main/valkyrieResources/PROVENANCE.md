# Icon provenance

These SVG files are icons from [Lucide](https://github.com/lucide-icons/lucide), release 1.94.0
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
ellipsis-vertical, flag, link-off, lock, map-pin-off, rotate-cw, settings, shield-check, signal,
signal-high, signal-low, signal-medium, signal-zero, thermometer, triangle-exclamation-point,
wifi.
