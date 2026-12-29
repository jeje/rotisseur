#!/usr/bin/env bash
# Check that an APK carries the licence text of every crate the core links into it, as MIT and
# Apache-2.0 ask (docs/decisions/0003-rust-dependencies.md), and those of the open-source
# components inside Google Play services (docs/RELEASE.md).
#
#   check-apk-licences.sh <apk>
#
# The file is extracted from the APK, then checked by scripts/check-crate-licences.sh against
# what the core's bindings crate links for the app's one ABI.
set -euo pipefail

if [[ $# -ne 1 ]]; then
  echo "Usage: scripts/check-apk-licences.sh <apk>" >&2
  exit 64
fi

apk=$1
notice_path="assets/licenses/Rust-crates.txt"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

if ! unzip -p "$apk" "$notice_path" >"$work/Rust-crates.txt"; then
  echo "$apk has no $notice_path." >&2
  exit 1
fi

play_services_path="assets/licenses/Google-Play-services.txt"
if ! unzip -p "$apk" "$play_services_path" >"$work/Google-Play-services.txt" ||
  ! grep -q '^Used by:$' "$work/Google-Play-services.txt"; then
  echo "$apk has no licence text in $play_services_path." >&2
  exit 1
fi

NOTICE_NAME="$apk ($notice_path)" "$(dirname "$0")/check-crate-licences.sh" \
  "$work/Rust-crates.txt" rotisseur-uniffi aarch64-linux-android
