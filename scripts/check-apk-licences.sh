#!/usr/bin/env bash
# Check that an APK carries the licence text of every crate the core links into it, as MIT and
# Apache-2.0 ask (docs/decisions/0003-rust-dependencies.md).
#
#   check-apk-licences.sh <apk>
#
# The crates come from `cargo tree`, independently of cargo-about, which gathered the texts into
# the APK (android/app/core-licences). Each crate must appear, under its version, as an item of the
# list before a licence text.
set -euo pipefail

if [[ $# -ne 1 ]]; then
  echo "Usage: scripts/check-apk-licences.sh <apk>" >&2
  exit 64
fi

apk="$(cd "$(dirname "$1")" && pwd)/$(basename "$1")"
notice_path="assets/licenses/Rust-crates.txt"

cd "$(git rev-parse --show-toplevel)/core"

if ! notice=$(unzip -p "$apk" "$notice_path"); then
  echo "$apk has no $notice_path." >&2
  exit 1
fi

# What the Android library links: the bindings crate's normal dependencies, for the app's one ABI,
# without the workspace's own crates. `{p}` prints `name vX.Y.Z`, then ` (path)`, ` (proc-macro)`
# or ` (*)` for some.
crates=$(
  cargo tree --locked --package rotisseur-uniffi --target aarch64-linux-android \
    --edges normal --prefix none --format '{p}' |
    sed -E 's/ \(.*$//; s/ v([0-9])/ \1/' |
    grep --invert-match '^rotisseur-' |
    sort --unique
)

if [[ -z "$crates" ]]; then
  echo "cargo tree listed no crate: the check would prove nothing." >&2
  exit 1
fi

missing=0
count=0
while IFS= read -r crate; do
  count=$((count + 1))
  if ! grep --quiet --fixed-strings --line-regexp "  - $crate" <<<"$notice"; then
    echo "No licence text for $crate in $notice_path." >&2
    missing=$((missing + 1))
  fi
done <<<"$crates"

if [[ $missing -gt 0 ]]; then
  echo "$missing of $count crates the core links have no licence text in the APK." >&2
  exit 1
fi
echo "The APK carries the licence text of each of the $count crates the core links."
