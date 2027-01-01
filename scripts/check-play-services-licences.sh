#!/usr/bin/env bash
# Check that an APK carries the licence texts of the open-source components inside the Google Play
# services libraries it links, which the build's `rotisseur.play-services-licences` plugin gathers
# (docs/RELEASE.md): the phone's APK, through scripts/check-apk-licences.sh, and the watch's, which
# links no core.
#
#   check-play-services-licences.sh <apk>
set -euo pipefail

if [[ $# -ne 1 ]]; then
  echo "Usage: scripts/check-play-services-licences.sh <apk>" >&2
  exit 64
fi

apk=$1
notice_path="assets/licenses/Google-Play-services.txt"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

if ! unzip -p "$apk" "$notice_path" >"$work/Google-Play-services.txt" ||
  ! grep -q '^Used by:$' "$work/Google-Play-services.txt"; then
  echo "$apk has no licence text in $notice_path." >&2
  exit 1
fi
