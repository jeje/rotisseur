#!/usr/bin/env python3
"""Check that the gateway's entities are the ones its README promises.

The README's entity table must list exactly the keys the component's schema accepts, under the
standard names the component holds and the example configuration and the package give them, with
the Home Assistant entity
identifiers those names produce after the `<device>` placeholder, which stands for the name of the
device the blocks are added to; and no entity name may mention an oven, since the probe's ambient
is not the oven's temperature (docs/PROTOCOL.md § 4.8). Standard library only: the files' few lines
are read by indentation, as ESPHome's own tags make a plain YAML loader refuse such files.
"""

import ast
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
COMPONENT = ROOT / "esphome/components/rotisseur/__init__.py"
README = ROOT / "esphome/README.md"
# The example's blocks, and the package that carries the same blocks for an import.
CONFIGURATIONS = [ROOT / "esphome/example.yaml", ROOT / "esphome/rotisseur.yaml"]


def component_entities():
    """The keys of the component's SENSORS and TEXT_SENSORS dicts, and its NAMES, constants
    resolved."""
    tree = ast.parse(COMPONENT.read_text(), str(COMPONENT))
    constants = {}
    keys = set()
    names = {}
    for node in tree.body:
        if not isinstance(node, ast.Assign) or len(node.targets) != 1:
            continue
        target = node.targets[0]
        if not isinstance(target, ast.Name):
            continue
        if isinstance(node.value, ast.Constant) and isinstance(node.value.value, str):
            constants[target.id] = node.value.value
        elif target.id in ("SENSORS", "TEXT_SENSORS") and isinstance(node.value, ast.Dict):
            for key in node.value.keys:
                keys.add(constants[key.id] if isinstance(key, ast.Name) else key.value)
        elif target.id == "NAMES" and isinstance(node.value, ast.Dict):
            for key, value in zip(node.value.keys, node.value.values):
                key = constants[key.id] if isinstance(key, ast.Name) else key.value
                names[key] = value.value
    if not keys:
        sys.exit(f"{COMPONENT}: no SENSORS or TEXT_SENSORS dict found")
    if not names:
        sys.exit(f"{COMPONENT}: no NAMES dict found")
    return keys, names


def readme_rows():
    """Key -> (name, entity id) from the README table whose header starts with `| Key`."""
    rows = {}
    in_table = False
    for line in README.read_text().splitlines():
        if line.startswith("| Key "):
            in_table = True
            continue
        if not in_table:
            continue
        if not line.startswith("|"):
            break
        cells = [cell.strip() for cell in line.strip("|").split("|")]
        if set(cells[0]) <= set("-: "):
            continue
        rows[cells[0].strip("`")] = (cells[1], cells[2].strip("`"))
    if not rows:
        sys.exit(f"{README}: no entity table with a `| Key` header")
    return rows


def configuration_names(path):
    """Key -> name under a configuration's thermomix_sensor."""
    names = {}
    in_probe = False
    key = None
    for line in path.read_text().splitlines():
        stripped = line.strip()
        if not stripped or stripped.startswith("#"):
            continue
        indent = len(line) - len(line.lstrip(" "))
        if indent == 0:
            in_probe = stripped == "rotisseur:"
            continue
        if not in_probe:
            continue
        if indent == 6 and stripped.endswith(":"):
            key = stripped[:-1]
        elif indent == 8 and stripped.startswith("name:") and key:
            names[key] = stripped.partition(":")[2].strip()
    if not names:
        sys.exit(f"{path}: no named Rotisseur entity")
    return names


def object_id(text):
    """Home Assistant's slug of a name: lower case, runs of other characters as one `_`."""
    return re.sub(r"[^a-z0-9]+", "_", text.lower()).strip("_")


def main():
    errors = []
    keys, standard_names = component_entities()
    rows = readme_rows()

    if set(rows) != keys:
        errors.append(f"README keys {sorted(rows)} differ from the schema's {sorted(keys)}")
    if set(standard_names) != keys:
        errors.append(
            f"NAMES keys {sorted(standard_names)} differ from the schema's {sorted(keys)}"
        )
    for key, (name, _) in sorted(rows.items()):
        if key in standard_names and standard_names[key] != name:
            errors.append(f"{key}: README names it {name!r}, the component {standard_names[key]!r}")
    for key, (name, entity_id) in sorted(rows.items()):
        expected = f"sensor.<device>_{object_id(name)}"
        if entity_id != expected:
            errors.append(f"{key}: README gives {entity_id}, Home Assistant makes {expected}")
    for path in CONFIGURATIONS:
        names = configuration_names(path)
        where = path.relative_to(ROOT)
        if set(names) != keys:
            errors.append(f"{where} keys {sorted(names)} differ from the schema's {sorted(keys)}")
        for key, (name, _) in sorted(rows.items()):
            if key in names and names[key] != name:
                errors.append(f"{key}: README names it {name!r}, {where} {names[key]!r}")
        for key, name in sorted(names.items()):
            if "oven" in name.lower():
                errors.append(f"{key}: {where} names it {name!r}, which mentions an oven")

    for error in errors:
        print(f"esphome entities: {error}", file=sys.stderr)
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main())
