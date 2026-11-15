#!/usr/bin/env bash
# Downloads Nothing's Glyph Matrix SDK into app/libs.
# The SDK licence forbids redistribution, so the .aar is git-ignored and fetched per machine.
# Licence: https://github.com/Nothing-Developer-Programme/GlyphMatrix-Developer-Kit/blob/main/LICENSE.md
set -euo pipefail
cd "$(dirname "$0")/.."
VERSION="${GLYPH_SDK_VERSION:-2.0}"
URL="https://raw.githubusercontent.com/Nothing-Developer-Programme/GlyphMatrix-Developer-Kit/main/glyph-matrix-sdk-${VERSION}.aar"
mkdir -p app/libs
curl -fL --retry 2 -o "app/libs/glyph-matrix-sdk-${VERSION}.aar" "$URL"
unzip -tq "app/libs/glyph-matrix-sdk-${VERSION}.aar" >/dev/null
echo "Glyph Matrix SDK ${VERSION} -> app/libs/"
