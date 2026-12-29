#!/usr/bin/env bash
# Check the ESPHome gateway for each chip given, on a stand-in for an existing device
# (esphome/tests/device.yaml) with placeholder secrets, in esphome/.esphome/check, which keeps
# ESPHome's builds between runs. Expects the core's builds and licence texts in the component's
# lib/, as `just esphome-build` and `just esphome-licences` write them.
#
# For each chip, the package is compiled with a Bluetooth proxy (esphome/tests/package-with-proxy.yaml)
# from a release tree that scripts/esphome-release-tree.sh made on a scratch copy of esphome/: what
# a device importing a release tag compiles. On the ESP32, the example's blocks (esphome/example.yaml)
# are compiled too, from the clone, and each esphome/tests/*.yaml case with an `# Expect:` line is
# validated: `valid`, or the error ESPHome must give. A case may also name its board
# (`# Board:`), take the component without its builds (`# Without builds`), list what the
# validated configuration shows (`# Shows:`) or lacks (`# Lacks:`), as extended regular
# expressions matched line by line, and ask to be compiled once validated (`# Compile`).
#
# Usage: scripts/check-esphome.sh [chip...], chips among esp32 esp32s3 esp32c3 esp32c6 (default: all)
set -euo pipefail

board_of() {
    case $1 in
        esp32) echo m5stack-atom ;;
        esp32s3) echo esp32-s3-devkitc-1 ;;
        esp32c3) echo esp32-c3-devkitm-1 ;;
        esp32c6) echo esp32-c6-devkitc-1 ;;
        *) echo "$1: not a supported chip (esp32 esp32s3 esp32c3 esp32c6)" >&2; return 1 ;;
    esac
}

root=$(git rev-parse --show-toplevel)
cd "$root"
chips=("$@")
[[ ${#chips[@]} -gt 0 ]] || chips=(esp32 esp32s3 esp32c3 esp32c6)
for chip in "${chips[@]}"; do board_of "$chip" > /dev/null; done

component=esphome/components/rotisseur
lib=$root/$component/lib
if [[ ! -f $lib/Rust-crates.txt ]]; then
  echo "$lib: no builds, run just esphome-build, then just esphome-licences" >&2
  exit 1
fi
work=$root/esphome/.esphome/check
mkdir -p "$work"

# ESPHome wants a 32-byte key in base64, and refuses one of zeros. The probes' addresses are
# locally administered ones, written by format so that no address sits in the repository.
key=$(printf 'placeholder-key-for-example-only' | base64)
{
    printf '%s\n' 'wifi_ssid: "example"' 'wifi_password: "placeholder"' "api_encryption_key: \"$key\"" \
        'web_server_password: "placeholder"'
    printf 'probe_%s: "02:00:00:00:00:%02x"\n' a 1 b 2
} > "$work/secrets.yaml"

# One folder per configuration, since ESPHome builds in the configuration's folder and the
# stand-in device keeps one name: the configuration, its secrets, and what it includes.
configuration() {
    local dir=$work/$1 package=$2
    shift 2
    mkdir -p "$dir"
    cat esphome/tests/device.yaml "$@" > "$dir/device.yaml"
    ln -sfn "$work/secrets.yaml" "$dir/secrets.yaml"
    ln -sfn "$root/esphome/components" "$dir/components"
    ln -sfn "$package" "$dir/rotisseur.yaml"
    echo "$dir/device.yaml"
}

# The release tree, made from the esphome/ files git knows of, with the builds of the clone.
release=$work/release
rm -rf "$release"
mkdir -p "$release"
while IFS= read -r -d '' file; do
    [[ -e $file ]] || continue
    mkdir -p "$release/$(dirname "$file")"
    cp -p "$file" "$release/$file"
done < <(git ls-files --cached --others --exclude-standard -z -- esphome)
(
    cd "$release"
    git init --quiet
    git add --all
    git -c user.name=check -c user.email=check@invalid -c core.hooksPath=/dev/null \
        commit --quiet --no-gpg-sign --message "main"
    "$root/scripts/esphome-release-tree.sh" esphome-0 "$lib"
)
# Only the script above needs the repository, and tools that clean up worktrees keep one that
# contains another repository.
rm -rf "$release/.git"

for chip in "${chips[@]}"; do
    board=$(board_of "$chip")
    config=$(configuration "package-$chip" "$release/esphome/rotisseur.yaml" esphome/tests/package-with-proxy.yaml)
    echo "== $chip ($board): the package from a release tree, with a Bluetooth proxy"
    esphome -s board "$board" -s rotisseur_component_source "$release/esphome/components" compile "$config"
done

[[ " ${chips[*]} " == *" esp32 "* ]] || exit 0

echo "== esp32: the example's blocks, from the clone"
config=$(configuration example "$root/esphome/rotisseur.yaml" esphome/example.yaml)
esphome -s board "$(board_of esp32)" compile "$config"

# The component without its builds, as a branch carries it.
bare=$work/bare
rm -rf "$bare"
mkdir -p "$bare"
cp -R "$root/$component" "$bare/"
rm -rf "$bare/rotisseur/lib" "$bare/rotisseur/__pycache__"

for case in esphome/tests/*.yaml; do
    expect=$(sed -n 's/^# Expect: //p' "$case")
    [[ -n $expect ]] || continue
    board=$(sed -n 's/^# Board: //p' "$case")
    source=$root/esphome/components
    grep -qx '# Without builds' "$case" && source=$bare
    config=$(configuration case "$root/esphome/rotisseur.yaml" "$case")
    log=$work/case/config.log
    if esphome -s board "${board:-$(board_of esp32)}" -s rotisseur_component_source "$source" \
        config --show-secrets "$config" > "$log" 2>&1; then
        [[ $expect == valid ]] || { echo "$case: valid, but expected: $expect" >&2; exit 1; }
    elif [[ $expect == valid ]] || ! grep -qF -- "$expect" "$log"; then
        cat "$log" >&2
        echo "$case: expected: $expect" >&2
        exit 1
    fi
    while IFS= read -r shown; do
        grep -qE -- "$shown" "$log" || { cat "$log" >&2; echo "$case: does not show: $shown" >&2; exit 1; }
    done < <(sed -n 's/^# Shows: //p' "$case")
    while IFS= read -r lacking; do
        ! grep -qE -- "$lacking" "$log" || { cat "$log" >&2; echo "$case: shows: $lacking" >&2; exit 1; }
    done < <(sed -n 's/^# Lacks: //p' "$case")
    if grep -qx '# Compile' "$case"; then
        echo "== $case: compile"
        esphome -s board "${board:-$(board_of esp32)}" -s rotisseur_component_source "$source" \
            compile "$config"
    fi
    echo "$case: $expect"
done
