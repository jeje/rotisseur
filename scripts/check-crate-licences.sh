#!/usr/bin/env bash
# Check that a licence file carries the text of every crate a package of the core links, as MIT
# and Apache-2.0 ask (docs/decisions/0003-rust-dependencies.md).
#
#   check-crate-licences.sh <file> <package> <target>...
#
# The crates come from `cargo tree`, for each target given (`all` reads every target),
# independently of cargo-about, which gathered the texts. Each crate must appear, under its
# version, as an item of the list before a licence text. Messages name the file as NOTICE_NAME
# says, when set.
set -euo pipefail

if [[ $# -lt 3 ]]; then
  echo "Usage: scripts/check-crate-licences.sh <file> <package> <target>..." >&2
  exit 64
fi

file=$1
package=$2
shift 2

if [[ ! -f "$file" ]]; then
  echo "$file is missing." >&2
  exit 1
fi
notice=$(<"$file")
name=${NOTICE_NAME:-$file}

cd "$(git rev-parse --show-toplevel)/core"

# The package's normal dependencies, without the workspace's own crates. `{p}` prints
# `name vX.Y.Z`, then ` (path)`, ` (proc-macro)` or ` (*)` for some.
crates=$(
  for target in "$@"; do
    cargo tree --locked --package "$package" --target "$target" \
      --edges normal --prefix none --format '{p}'
  done |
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
    echo "No licence text for $crate in $name." >&2
    missing=$((missing + 1))
  fi
done <<<"$crates"

if [[ $missing -gt 0 ]]; then
  echo "$missing of $count crates $package links have no licence text in $name." >&2
  exit 1
fi
echo "$name carries the licence text of each of the $count crates $package links."
