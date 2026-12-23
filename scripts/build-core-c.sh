#!/usr/bin/env bash
# Build rotisseur-c as the static library a firmware links, and check that it exports nothing but
# the `rotisseur_*` functions.
#
#   build-core-c.sh <target> [output]
#
# Run from core/. The library is built with link-time optimisation (profile `firmware`), which
# leaves one object holding the crate and what it uses of `core`. Its archive still carries the
# compiler's own objects (compiler_builtins), whose global symbols could collide with the
# firmware's: every global symbol but `rotisseur_*` is made local, then `nm` confirms it. Extra
# cargo arguments, such as `+esp` or `-Zbuild-std=core` for the ESP32's Xtensa cores, come
# through CARGO_PREFIX and CARGO_EXTRA.
set -euo pipefail

if [[ $# -lt 1 || $# -gt 2 ]]; then
  echo "Usage: scripts/build-core-c.sh <target> [output]" >&2
  exit 2
fi
target="$1"
output="${2:-}"

# shellcheck disable=SC2086 # CARGO_PREFIX and CARGO_EXTRA hold words to split
cargo ${CARGO_PREFIX:-} rustc --locked ${CARGO_EXTRA:-} -p rotisseur-c --target "$target" \
  --profile firmware --crate-type staticlib
built="target/$target/firmware/librotisseur_c.a"

# rust-objcopy ships with the pinned toolchain (core/rust-toolchain.toml), whatever the target.
sysroot=$(rustc --print sysroot)
host=$(rustc -vV | sed -n 's/^host: //p')
objcopy="$sysroot/lib/rustlib/$host/bin/rust-objcopy"
# rust-objcopy loads LLVM from the sysroot: DYLD_LIBRARY_PATH on macOS, LD_LIBRARY_PATH on Linux.
export DYLD_LIBRARY_PATH="$sysroot/lib"
export LD_LIBRARY_PATH="$sysroot/lib${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}"
guarded="target/$target/firmware/librotisseur_c.guarded.a"
"$objcopy" --wildcard --keep-global-symbol='rotisseur_*' "$built" "$guarded"

# nm runs alone, so that set -e stops the script when it cannot read the archive.
defined=$(nm -g --defined-only "$guarded")
undefined=$(nm -u "$guarded")
leaked=$(awk 'NF == 3 { print $3 }' <<<"$defined" | grep -v '^rotisseur_' || true)
if [[ -n "$leaked" ]]; then
  echo "librotisseur_c.a exports symbols other than rotisseur_*:" >&2
  echo "$leaked" >&2
  exit 1
fi
# What the library calls, the firmware's runtime provides, except the 128-bit helpers (`__udivti3`
# and the like): the 32-bit libgcc of ESP-IDF has none, and the link would fail.
wide=$(awk '{ print $NF }' <<<"$undefined" | grep -E '^__[a-z]+ti[0-9]$' | sort -u || true)
if [[ -n "$wide" ]]; then
  echo "librotisseur_c.a calls 128-bit helpers that an ESP32 firmware does not have:" >&2
  echo "$wide" >&2
  exit 1
fi
exported=$(grep -c ' T rotisseur_' <<<"$defined" || true)
if [[ "$exported" -eq 0 ]]; then
  echo "librotisseur_c.a exports no rotisseur_* function" >&2
  exit 1
fi
echo "$guarded exports rotisseur_* only: $exported functions."

if [[ -n "$output" ]]; then
  mkdir -p "$(dirname "$output")"
  cp "$guarded" "$output"
fi
