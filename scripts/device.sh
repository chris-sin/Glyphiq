#!/usr/bin/env bash
# Helpers for a Nothing Phone (3) connected over USB or wireless adb.
#   scripts/device.sh check     device info + is it a Phone (3)?
#   scripts/device.sh install   build and install the debug app, then launch it
#   scripts/device.sh toys      open Nothing's Glyph Toys manager (add our toys to the Glyph Button)
#   scripts/device.sh logs      follow Glyph logs from the app and toys
#   scripts/device.sh screen    mirror the phone screen (needs: brew install scrcpy)
#   scripts/device.sh shot [f]  save a screenshot (default build/phone.png); wakes the screen, never unlocks
#   scripts/device.sh awake on|off  keep the plugged-in screen on while testing; off puts the phone's own setting back
#   scripts/device.sh wifi      switch the USB-connected phone to wireless adb
set -euo pipefail
cd "$(dirname "$0")/.."
ADB="${ANDROID_HOME:-$HOME/Library/Android/sdk}/platform-tools/adb"
APP_ID="com.oxkrish.glyphiq"
export JAVA_HOME="${JAVA_HOME:-/Applications/Android Studio.app/Contents/jbr/Contents/Home}"

case "${1:-check}" in
  check)
    "$ADB" devices -l
    echo "manufacturer: $("$ADB" shell getprop ro.product.manufacturer)"
    echo "model:        $("$ADB" shell getprop ro.product.model)"
    echo "android:      $("$ADB" shell getprop ro.build.version.release)"
    echo "nothing os:   $("$ADB" shell getprop ro.build.display.id)"
    ;;
  install)
    ./gradlew :app:installDebug
    "$ADB" shell am start -n "$APP_ID/.MainActivity"
    ;;
  toys)
    "$ADB" shell am start -n com.nothing.thirdparty/com.nothing.thirdparty.matrix.toys.manager.ToysManagerActivity
    ;;
  logs)
    "$ADB" logcat -v time -s GlyphMatrix GlyphToy RingtoneComposer RingtoneCodec RingtoneStore AndroidRuntime
    ;;
  screen)
    scrcpy --stay-awake
    ;;
  shot)
    OUT="${2:-build/phone.png}"
    mkdir -p "$(dirname "$OUT")"
    "$ADB" shell input keyevent KEYCODE_WAKEUP
    sleep 1
    if "$ADB" shell dumpsys window | grep -q "isKeyguardShowing=true"; then
      echo "warning: phone is locked; the screenshot shows the lock screen" >&2
    fi
    "$ADB" exec-out screencap -p > "$OUT"
    echo "$OUT"
    ;;
  awake)
    KEY=stay_on_while_plugged_in
    SAVED=build/stay-awake.saved # the phone's own value, kept until "off"
    case "${2:-}" in
      on)
        mkdir -p build
        [ -f "$SAVED" ] || "$ADB" shell settings get global $KEY > "$SAVED"
        "$ADB" shell settings put global $KEY 7
        "$ADB" shell input keyevent KEYCODE_WAKEUP
        ;;
      off)
        [ -f "$SAVED" ] || { echo "nothing to put back"; exit 0; }
        VALUE=$(tr -dc 0-9 < "$SAVED")
        "$ADB" shell settings put global $KEY "${VALUE:-0}"
        rm "$SAVED"
        ;;
      *) echo "usage: scripts/device.sh awake on|off" >&2; exit 2 ;;
    esac
    echo "$KEY = $("$ADB" shell settings get global $KEY)"
    ;;
  wifi)
    IP=$("$ADB" shell ip -f inet addr show wlan0 | awk '/inet /{print $2}' | cut -d/ -f1)
    "$ADB" tcpip 5555 && sleep 1 && "$ADB" connect "$IP:5555"
    ;;
  *) sed -n '2,11p' "$0"; exit 2 ;;
esac
