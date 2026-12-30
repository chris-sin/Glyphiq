#!/usr/bin/env bash
# Puts the signed release APK on GitHub Releases, with its section of CHANGELOG.md as the notes.
# The signing key stays on this computer: build the APK in Android Studio (Generate Signed App Bundle or APK) first.
#
#   scripts/release.sh --check    # only check that everything is ready
#   scripts/release.sh [apk]      # check, ask, then publish (default: app/release/app-release.apk)
set -euo pipefail
cd "$(dirname "$0")/.."

REPO="chris-sin/Glyphiq"
CHECK=false
if [ "${1:-}" = "--check" ]; then CHECK=true; shift; fi
APK="${1:-app/release/app-release.apk}"
fail() { echo "Not released: $*" >&2; exit 1; }

[ -f "$APK" ] || fail "$APK doesn't exist. Build the signed release APK first."
export JAVA_HOME="${JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}"
SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
TOOLS="$(find "$SDK/build-tools" -mindepth 1 -maxdepth 1 -name '[0-9]*' ! -name '*-*' | sort -V | tail -n 1)"

# Signed, and not with the debug key.
CERT="$("$TOOLS/apksigner" verify --print-certs "$APK" 2>/dev/null)" || fail "$APK isn't signed."
if grep -q 'CN=Android Debug' <<< "$CERT"; then fail "$APK is signed with the debug key."; fi
FINGERPRINT="$(sed -n 's/.*certificate SHA-256 digest: //p' <<< "$CERT" | head -n 1)"

BADGING="$("$TOOLS/aapt2" dump badging "$APK")"
if grep -q '^application-debuggable' <<< "$BADGING"; then fail "$APK is a debug build."; fi
VERSION="$(sed -n "s/^package:.* versionName='\([^']*\)'.*/\1/p" <<< "$BADGING")"
TAG="v$VERSION"

# Built from the code that is on main. A commit made after the build doesn't count: build again.
git fetch --quiet origin main
COMMIT="$(git rev-parse origin/main)"
BUILT="$(unzip -p "$APK" META-INF/version-control-info.textproto | sed -n 's/.*revision: "\([0-9a-f]*\)".*/\1/p')"
[ -n "$BUILT" ] || fail "$APK doesn't say which commit it was built from."
git diff --quiet "$BUILT" "$COMMIT" -- app glyph-core gradle build.gradle.kts settings.gradle.kts gradle.properties ||
  fail "$APK was built from ${BUILT:0:7}, and the app's code on main (${COMMIT:0:7}) is different. Commit, merge into main, then build it again."

NOTES="$(mktemp)"
trap 'rm -f "$NOTES"' EXIT
{ git show "$COMMIT:CHANGELOG.md" 2>/dev/null || true; } |
  awk -v heading="## $VERSION" '$0 == heading {on = 1; next} /^## / {on = 0} on' > "$NOTES"
grep -q '[^[:space:]]' "$NOTES" || fail "CHANGELOG.md on main has no '## $VERSION' section."

TAGS="$(gh release list --repo "$REPO" --limit 1000 --json tagName --jq '.[].tagName')"
if grep -qxF "$TAG" <<< "$TAGS"; then fail "$TAG is already on GitHub."; fi

# The checks on GitHub passed for this commit.
CI="$(curl -fsSL "https://api.github.com/repos/$REPO/commits/$COMMIT/check-runs" | python3 -c '
import json, sys
runs = [r for r in json.load(sys.stdin)["check_runs"] if r["name"] == "Build and lint"]
print(runs[0]["conclusion"] or runs[0]["status"] if runs else "missing")')"
[ "$CI" = success ] || fail "the 'Build and lint' check on main is '$CI', not 'success'."

SHA="$(shasum -a 256 "$APK" | cut -d ' ' -f 1)"
printf '\n---\n\nAPK SHA-256: `%s`\n\nSigning certificate SHA-256: `%s`\n' "$SHA" "$FINGERPRINT" >> "$NOTES"

echo "Ready: Glyphiq $VERSION, from ${COMMIT:0:7} on main"
echo "Signing certificate: $FINGERPRINT"
if $CHECK; then exit 0; fi
read -r -p "Publish $TAG on GitHub? [y/N] " answer
[ "$answer" = y ] || fail "you said no."

OUT="$(mktemp -d)"
trap 'rm -rf "$NOTES" "$OUT"' EXIT
cp "$APK" "$OUT/Glyphiq-$VERSION.apk"
gh release create "$TAG" "$OUT/Glyphiq-$VERSION.apk" --repo "$REPO" --target "$COMMIT" \
  --title "Glyphiq $VERSION" --notes-file "$NOTES"
