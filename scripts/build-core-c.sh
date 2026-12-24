#!/usr/bin/env bash
# Build rotisseur-c as the relocatable object a firmware links, and check that it exports nothing
# but the `rotisseur_*` functions.
#
#   build-core-c.sh <target> [output]
#
# Run from core/. Under profile `firmware` (link-time optimisation, one codegen unit), rustc emits
# one object holding the crate and what it uses of `core`, about 20 KB. The static archive of the
# same build also carries the compiler's own objects (compiler_builtins), up to 6 MB, whose
# helpers the firmware's runtime already has: the object leaves those to it. Every global symbol
# but `rotisseur_*` is made local, then `nm` confirms it, and the audit itself is tested on a copy
# given one more global. Extra cargo arguments, such as `+esp` or `-Zbuild-std=core` for the
# ESP32's Xtensa cores, come through CARGO_PREFIX and CARGO_EXTRA.
set -euo pipefail

if [[ $# -lt 1 || $# -gt 2 ]]; then
  echo "Usage: scripts/build-core-c.sh <target> [output]" >&2
  exit 2
fi
target="$1"
output="${2:-}"

dir="target/$target/firmware"
mkdir -p "$dir"
built="$dir/rotisseur_c.o"
# shellcheck disable=SC2086 # CARGO_PREFIX and CARGO_EXTRA hold words to split
cargo ${CARGO_PREFIX:-} rustc --locked ${CARGO_EXTRA:-} -p rotisseur-c --target "$target" \
  --profile firmware --crate-type staticlib -- --emit="link,obj=$built"

# rust-objcopy ships with the pinned toolchain (core/rust-toolchain.toml), whatever the target.
sysroot=$(rustc --print sysroot)
host=$(rustc -vV | sed -n 's/^host: //p')
objcopy="$sysroot/lib/rustlib/$host/bin/rust-objcopy"
# rust-objcopy loads LLVM from the sysroot: DYLD_LIBRARY_PATH on macOS, LD_LIBRARY_PATH on Linux.
export DYLD_LIBRARY_PATH="$sysroot/lib"
export LD_LIBRARY_PATH="$sysroot/lib${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}"
guarded="$dir/rotisseur_c.guarded.o"
"$objcopy" --wildcard --keep-global-symbol='rotisseur_*' "$built" "$guarded"

# Fails, naming the object, unless it defines `rotisseur_*` functions as its only globals and
# calls no 128-bit helper.
audit() {
  local object="$1" defined undefined leaked wide exported
  # nm runs alone, so that set -e stops the script when it cannot read the object.
  defined=$(nm -g --defined-only "$object")
  undefined=$(nm -u "$object")
  # A global the firmware also defines (memcpy, __udivdi3…) would shadow it or collide with it.
  leaked=$(awk 'NF == 3 { print $3 }' <<<"$defined" | grep -v '^rotisseur_' || true)
  if [[ -n "$leaked" ]]; then
    echo "$object exports symbols other than rotisseur_*:" >&2
    echo "$leaked" >&2
    return 1
  fi
  # What the object calls, the firmware's runtime provides, except the 128-bit helpers
  # (`__udivti3` and the like): the 32-bit libgcc of ESP-IDF has none, and the link would fail.
  wide=$(awk '{ print $NF }' <<<"$undefined" | grep -E '^__[a-z]+ti[0-9]$' | sort -u || true)
  if [[ -n "$wide" ]]; then
    echo "$object calls 128-bit helpers that an ESP32 firmware does not have:" >&2
    echo "$wide" >&2
    return 1
  fi
  exported=$(grep -c ' T rotisseur_' <<<"$defined" || true)
  if [[ "$exported" -eq 0 ]]; then
    echo "$object exports no rotisseur_* function" >&2
    return 1
  fi
  echo "$object exports rotisseur_* only: $exported functions."
}

audit "$guarded"
leaky="$dir/rotisseur_c.leaky.o"
"$objcopy" --add-symbol='memcpy=.text:0,global,function' "$guarded" "$leaky"
if audit "$leaky" 2>/dev/null; then
  echo "The audit accepted an object that defines memcpy." >&2
  exit 1
fi

if [[ -n "$output" ]]; then
  mkdir -p "$(dirname "$output")"
  cp "$guarded" "$output"
fi
