#!/usr/bin/env bash
# One HTML page that plays every light on every phone, from the exact frames the phone gets.
# Lights and phones come from the code, so new ones appear by themselves. Run it again after any change.
#
#   ./scripts/light-gallery.sh                    # -> tmp/light-gallery.html
#   ./scripts/light-gallery.sh tmp/before.html    # another file, e.g. to compare before and after
set -euo pipefail
cd "$(dirname "$0")/.."
OUT="${1:-tmp/light-gallery.html}"
./gradlew -q --console=plain exportLightGallery "-Pgallery=$OUT"
