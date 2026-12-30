#!/usr/bin/env python3
"""End-to-end test of Glyphiq on a real Nothing Phone (3), over adb.

What it does:
- Builds the release APK, signs it with the local debug key unless the build is already signed, and installs it.
- Drives the app like a user. It finds things by their on-screen text, never by screen position.
- Checks the settings cards (the same order on every light, Brightness kept across effects) and smoothness:
  frame times (janky share, 95th/99th percentile) while scrolling, changing screens and playing previews,
  on the profile-compiled release code, as after a store install.
- Runs Progress indicators with real apps: a Clock timer, a browser download (a file served from this computer),
  a Play Store install (removed again; it needs internet) and Google Maps directions (location goes on for it).
- Checks that each feature really reaches the Glyph Matrix by reading Nothing's Glyph service log. The SDK
  can't read LEDs back, but NtGlyphServiceImpl logs every frame it shows, with the id of the light that won:
  123 = app lights (ours), 115 = a Glyph Toy / Nothing's charging light.

  ./scripts/e2e.py            # asks before wiping Glyphiq's data
  ./scripts/e2e.py --yes      # no questions (wipes Glyphiq's settings on the phone)
  ./scripts/e2e.py --no-build # use the newest release APK, also one signed in Android Studio (app/release)
  ./scripts/e2e.py --quick    # only what reaches the matrix and must give it back (see QUICK); all of it before a release
  ./scripts/e2e.py --only music,composer   # run some steps (names: see STEPS)
  ./scripts/e2e.py --stop                  # from another terminal: stop the run at once and give the phone back (Ctrl-C does the same)
  ./scripts/e2e.py --resume                # go on with it: only the steps that haven't passed yet, on the same APK
  ./scripts/e2e.py --phone 4a-pro          # the same as a Phone (4a) Pro, simulated in Developer options:
                                           # its lights must stay in the middle 13x13 of the back

Needs:
- The phone connected over adb, unlocked, in English.
- Glyph SDK fetched; ffmpeg isn't needed.
- It starts from a fresh app (pm clear) and ends with one, so your Glyphiq settings on the phone are lost.

Restored at the end:
- the screen timeout setting;
- notification listener access;
- battery simulation;
- the media volume (a muted phone plays at the lowest step: with no sound the visualizer has nothing to follow);
- battery-optimisation exemption;
- test media and the files it saved.

The two "Glyphiq E2E" notifications from the shell can't be removed by adb: swipe them away.

Privacy: the script never prints UI text that isn't ours. The file picker shows the user's accounts and files,
so it only searches for its own test file there. Screenshots of failures go to build/e2e/ (git-ignored).
"""
from __future__ import annotations

import argparse
import base64
import functools
import hashlib
import http.server
import json
import os
import re
import signal
import struct
import subprocess
import sys
import tempfile
import threading
import time
import traceback
import xml.etree.ElementTree as ET
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PKG = "com.oxkrish.glyphiq"
LISTENER = f"{PKG}/{PKG}.trigger.GlyphNotificationListener"
OUT = ROOT / "build" / "e2e"
ADB = os.environ.get("ADB") or str(Path.home() / "Library/Android/sdk/platform-tools/adb")
JAVA_HOME = os.environ.get("JAVA_HOME_E2E", "/Applications/Android Studio.app/Contents/jbr/Contents/Home")
APP_LIGHT, TOY_LIGHT, TIMER_LIGHT = 123, 115, 111
SONG = ROOT / "glyph-core/build/test-song.wav"            # TestSong (MusicSyncTest writes it)
VIDEO = ROOT / "app/src/androidTest/assets/video/disc.mp4"  # synthetic disc video with audio
DEVICE_MEDIA = "/sdcard/Music"
SMALL = False  # --phone 4a-pro: every step runs with that phone simulated
SMALL_NAME = "Phone (4a) Pro"
simulating = False  # simulate() has run: the introduction before it is still this phone's own


# ---------------------------------------------------------------- adb basics

def adb(*args: str, check: bool = True, timeout: float = 60) -> str:
    r = subprocess.run([ADB, *args], capture_output=True, text=True, timeout=timeout)
    if check and r.returncode != 0:
        raise RuntimeError(f"adb {' '.join(args)} failed: {(r.stderr or r.stdout).strip()[:300]}")
    return r.stdout


def sh(cmd: str, check: bool = False) -> str:
    return adb("shell", cmd, check=check)


def device_time() -> float:
    return float(sh("date +%s.%N").strip() or time.time())


class Fail(Exception):
    pass


def expect(cond, msg: str):
    if not cond:
        raise Fail(msg)


def wait(pred, timeout: float, every: float = 0.5, what: str = "condition"):
    end = time.time() + timeout
    while True:
        v = pred()
        if v:
            return v
        if time.time() > end:
            raise Fail(f"timed out after {timeout:.0f} s waiting for {what}")
        time.sleep(every)


# ---------------------------------------------------------------- UI (uiautomator)

class Node:
    def __init__(self, a: dict):
        self.text = a.get("text", "")
        self.desc = a.get("content-desc", "")
        self.checkable = a.get("checkable") == "true"
        self.checked = a.get("checked") == "true"
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", a.get("bounds", "[0,0][0,0]")))
        self.l, self.t, self.r, self.b = x1, y1, x2, y2

    @property
    def center(self):
        return (self.l + self.r) // 2, (self.t + self.b) // 2


READS = [0, 0.0]  # screen reads and the seconds they took: most of a run is spent here


def dump() -> list[Node]:
    start = time.time()
    try:
        return read_screen()
    finally:
        READS[0] += 1
        READS[1] += time.time() - start


def read_screen() -> list[Node]:
    for _ in range(4):
        out = sh("rm -f /sdcard/e2e-ui.xml; timeout 15 uiautomator dump /sdcard/e2e-ui.xml >/dev/null 2>&1; "
                 "cat /sdcard/e2e-ui.xml 2>/dev/null")
        if "<hierarchy" in out:
            xml = out[out.index("<?xml") if "<?xml" in out else out.index("<hierarchy"):]
            try:
                return [Node(n.attrib) for n in ET.fromstring(xml).iter("node")]
            except ET.ParseError:
                pass
        time.sleep(0.5)
    raise Fail("could not read the screen (uiautomator dump failed)")


def find(label: str, nodes=None, contains=False) -> Node | None:
    nodes = nodes if nodes is not None else dump()
    # A switch is described by its card's title: the title itself is meant.
    for v in (lambda n: n.text, lambda n: "" if n.checkable else n.desc):
        for n in nodes:
            if v(n) and (label in v(n) if contains else v(n) == label):
                return n
    return None


def on_screen(label: str, contains=False) -> bool:
    return find(label, contains=contains) is not None


@functools.cache
def size():
    m = re.search(r"(\d+)x(\d+)", sh("wm size"))
    return (int(m.group(1)), int(m.group(2))) if m else (1260, 2800)


def swipe(up: bool, slow: bool = False):
    """A scroll gesture; slow = a drag without a fling, so nothing is skipped between two reads."""
    w, h = size()
    a, b = int(h * 0.75), int(h * 0.35)
    x = int(w * 0.93)  # near the edge: a drag on a game preview steers the game instead of scrolling
    sh(f"input swipe {x} {a if up else b} {x} {b if up else a} {1500 if slow else 250}")
    time.sleep(0.6)


def scroll_to(label: str, contains=False, max_swipes=10) -> Node:
    n = find(label, contains=contains)
    for up in (True, False):
        for _ in range(max_swipes):
            if n:
                return n
            swipe(up)
            n = find(label, contains=contains)
    if n:
        return n
    raise Fail(f"'{label}' is not on the screen")


def tap_node(n: Node):
    x, y = n.center
    sh(f"input tap {x} {y}")
    time.sleep(0.8)


def tap(label: str, contains=False, scroll=True, timeout: float = 6):
    n = None
    end = time.time() + timeout
    while not n and time.time() < end:
        n = find(label, contains=contains)
        if not n:
            time.sleep(0.5)
    if not n and scroll:
        n = scroll_to(label, contains)
    expect(n, f"'{label}' is not on the screen")
    tap_node(n)


def wait_text(label: str, timeout: float = 10, contains=False):
    wait(lambda: on_screen(label, contains), timeout, what=f"'{label}'")


def card_switch(title: str) -> Node:
    """The switch of a Home card: above its title, to its right, nearest."""
    if scroll_to(title).b > size()[1] * 0.8:  # low on the page, the floating tabs cover the card's switch
        swipe(up=True, slow=True)
    nodes = dump()
    t = find(title, nodes)
    expect(t, f"Home card '{title}' not found")
    cands = [n for n in nodes if n.checkable and n.b <= t.t and t.t - n.b < 260 and n.l > t.l]
    expect(cands, f"no switch on the '{title}' card")
    return min(cands, key=lambda n: (t.t - n.b, n.l - t.l))


def back():
    n = find("Back")
    if n and n.desc == "Back":
        tap_node(n)
    else:
        sh("input keyevent BACK")
        time.sleep(0.8)


def focus() -> str:
    m = re.search(r"mCurrentFocus=Window\{\S+ \S+ ([^}]*)\}", sh("dumpsys window | grep mCurrentFocus"))
    return m.group(1) if m else ""


def launcher() -> str:
    out = sh(f"cmd package resolve-activity --brief -c android.intent.category.LAUNCHER "
             f"-a android.intent.action.MAIN {PKG}").strip().splitlines()
    return out[-1].strip() if out else f"{PKG}/.MainActivity"


def open_app():
    if "documentsui" in focus():  # a file picker a failed step left open
        back()
        back()
    sh(f"am start -n {launcher()}")
    wait(lambda: PKG in focus(), 10, what="Glyphiq in front")
    time.sleep(1)


def on_home(nodes=None) -> bool:
    """Home is the only screen with the Glyph | Sounds tab pill (always visible there)."""
    nodes = nodes if nodes is not None else dump()
    return any(n.desc == "Glyph" for n in nodes) and any(n.desc == "Sounds" for n in nodes)


def go_home_screen():
    """Back to Glyphiq's Home, Glyph tab, scrolled to the top, from anywhere in the app."""
    open_app()
    for _ in range(6):
        if on_home():
            break
        back()
        if PKG not in focus():  # backed out of the app
            open_app()
    expect(on_home(), "couldn't get back to Home")
    tap_node(next(n for n in dump() if n.desc == "Glyph"))
    for _ in range(4):
        swipe(up=False)
    wait_text("System", 15)


def open_developer():
    """Unlocks Developer options (in memory only) and opens them."""
    go_home_screen()
    tap("Settings", scroll=False)
    if on_home():  # once in many runs the tap is lost; said aloud, so that a button that fails often is noticed
        print("      the tap on Settings was lost, again")
        tap("Settings", scroll=False)
    x, y = scroll_to("Version ", contains=True).center
    for _ in range(7):
        sh(f"input tap {x} {y}")
    back()
    tap("Developer options")


def simulate():
    """Draw for a Phone (4a) Pro (Developer options, in memory only, so again after every restart)."""
    global simulating
    go_home_screen()
    if not on_screen(f"{SMALL_NAME} (simulated)", contains=True):
        open_developer()
        scroll_to("Simulate a phone")
        tap(SMALL_NAME)
        go_home_screen()
        wait_text(f"{SMALL_NAME} (simulated) · Glyph Matrix ready", 8)
        simulating = True
    # The beta note is back each time the app opens, and pushes the cards under the floating tabs.
    if on_screen("Close"):
        tap("Close", scroll=False)


def outside_small(vals: str) -> int:
    """Lit LEDs of a 25x25 frame outside the middle 13x13."""
    v = [x.strip() for x in vals.split(",")]
    return sum(1 for i, x in enumerate(v) if x not in ("", "0") and not (6 <= i % 25 <= 18 and 6 <= i // 25 <= 18))


def screenshot(name: str):
    OUT.mkdir(parents=True, exist_ok=True)
    with open(OUT / f"{name}.png", "wb") as f:
        f.write(subprocess.run([ADB, "exec-out", "screencap", "-p"], capture_output=True).stdout)


# ---------------------------------------------------------------- logs (one stream for the whole run)

class Log:
    """adb logcat streamed to a file: Nothing's Glyph service, our tags and every error."""

    def __init__(self):
        OUT.mkdir(parents=True, exist_ok=True)
        self.path = OUT / "logcat.txt"
        adb("logcat", "-c", check=False)
        adb("logcat", "-b", "crash", "-c", check=False)
        self.f = open(self.path, "w")
        self.p = subprocess.Popen(
            [ADB, "logcat", "-v", "epoch", "NtGlyphServiceImpl:D", "LiveVisualizer:V", "Triggers:V",
             "GlyphMatrix:V", "GlyphShow:V", "ActivityManager:I", "*:E"],
            stdout=self.f, stderr=subprocess.DEVNULL, text=True)

    def lines(self, since: float):
        self.f.flush()
        with open(self.path, errors="replace") as f:
            for line in f:
                m = re.match(r"\s*(\d+\.\d+)\s", line)
                if m and float(m.group(1)) >= since:
                    yield float(m.group(1)), line

    def frames(self, since: float, light: int | None = None):
        """(time, light id, lit LEDs, frame hash) for every matrix frame Nothing showed."""
        out = []
        for t, line in self.lines(since):
            m = re.search(r"selected id:(\d+).*?frameColors=\[([^\]]*)\]", line)
            if not m:
                continue
            lid = int(m.group(1))
            if light is not None and lid != light:
                continue
            vals = m.group(2)
            lit = sum(1 for v in vals.split(",") if v.strip() not in ("", "0"))
            out.append((t, lid, lit, hash(vals), outside_small(vals) if simulating and lid == APP_LIGHT else 0))
        return out

    def has(self, since: float, pattern: str) -> bool:
        return any(re.search(pattern, l) for _, l in self.lines(since))

    def stop(self):
        self.p.terminate()
        self.f.close()


LOG: Log


def expect_frames(since: float, light=APP_LIGHT, min_frames=10, min_lit=1, distinct=1, timeout=8.0, what=""):
    def ok():
        fr = [f for f in LOG.frames(since, light) if f[2] >= min_lit]
        return fr if len(fr) >= min_frames and len({f[3] for f in fr}) >= distinct else None
    try:
        fr = wait(ok, timeout, what=f"matrix frames ({what})")
    except Fail:
        got = LOG.frames(since)
        ids = sorted({f[1] for f in got})
        raise Fail(f"{what}: expected ≥{min_frames} frames of light {light} with ≥{min_lit} LEDs lit; "
                   f"saw {len(got)} frames, light ids {ids}, max lit {max((f[2] for f in got), default=0)}")
    out = max(f[4] for f in fr)
    expect(not out, f"{what}: {out} LEDs lit outside the {SMALL_NAME}'s 13x13")
    return fr


def service_running(name: str) -> bool:
    return f"{PKG}/{name}" in sh(f"dumpsys activity services {PKG}")


# ---------------------------------------------------------------- ringtone file check (Ogg Opus + AUTHOR)

def opus_tags(data: bytes) -> dict:
    """Parse the OpusTags packet (second Ogg packet, may span pages) into {KEY: value}."""
    packets, cur, pos = [], b"", 0
    while pos < len(data) and len(packets) < 2:
        expect(data[pos:pos + 4] == b"OggS", "not an Ogg file")
        nseg = data[pos + 26]
        lacing = data[pos + 27:pos + 27 + nseg]
        body = pos + 27 + nseg
        for l in lacing:
            cur += data[body:body + l]
            body += l
            if l < 255:
                packets.append(cur)
                cur = b""
        pos = body
    expect(len(packets) >= 2 and packets[0][:8] == b"OpusHead" and packets[1][:8] == b"OpusTags",
           "not an Ogg Opus file with tags")
    p = packets[1]
    vlen = struct.unpack_from("<I", p, 8)[0]
    i = 12 + vlen
    n = struct.unpack_from("<I", p, i)[0]
    i += 4
    tags = {}
    for _ in range(n):
        ln = struct.unpack_from("<I", p, i)[0]
        k, _, v = p[i + 4:i + 4 + ln].decode("utf-8").partition("=")
        tags[k.upper()] = v
        i += 4 + ln
    return tags


def check_glyph_file(media_id: str, duration_ms: int):
    tmp = Path(tempfile.mkdtemp()) / "saved.ogg"
    rel = sh(f"content query --uri content://media/external/audio/media/{media_id} --projection _data")
    m = re.search(r"_data=(\S.*\.ogg)", rel)
    expect(m, "saved file path not found in MediaStore")
    adb("pull", m.group(1).strip(), str(tmp))
    tags = opus_tags(tmp.read_bytes())
    for k in ("TITLE", "ALBUM", "COMPOSER", "CUSTOM1", "CUSTOM2", "AUTHOR"):
        expect(k in tags, f"tag {k} missing")
    dev, cols = ("FroggerPro", 169) if SMALL else (sh("getprop ro.product.device").strip(), 625)
    expect(tags["COMPOSER"] == f"v1-{dev} Glyph Composer", f"COMPOSER is {tags['COMPOSER']!r}")
    expect(tags["CUSTOM2"] == f"{cols}cols", f"CUSTOM2 is {tags['CUSTOM2']!r}")
    expect(len(tags["AUTHOR"]) <= 384 * 1024, f"AUTHOR is {len(tags['AUTHOR'])} chars, over the phone's budget")
    b64 = re.sub(r"\s", "", tags["AUTHOR"])
    csv = zlib.decompress(base64.b64decode(b64 + "=" * (-len(b64) % 4))).decode()
    rows = [r for r in csv.split("\r\n") if r]
    want = -(-duration_ms * 60 // 1000)
    expect(abs(len(rows) - want) <= 2, f"{len(rows)} light rows for {duration_ms} ms of audio (want ~{want})")
    widths = {len(r.rstrip(",").split(",")) for r in rows}
    expect(widths == {cols}, f"rows have {widths} values, want {cols}")
    lit_rows = sum(1 for r in rows if any(v not in ("", "0") for v in r.split(",")))
    expect(lit_rows > len(rows) // 2, f"only {lit_rows} of {len(rows)} rows have light")
    first_lit = next(i for i, r in enumerate(rows) if any(v not in ("", "0") for v in r.split(",")))
    expect(first_lit <= 15, f"lights start at row {first_lit} (> 0.25 s)")
    return len(rows), len(tags["AUTHOR"])


def media_rows(where: str) -> list[dict]:
    out = sh(f"content query --uri content://media/external/audio/media "
             f"--projection _id:_display_name:relative_path:is_ringtone:is_notification:duration "
             f"--where \"{where}\"")
    rows = []
    for line in out.splitlines():
        if line.startswith("Row:"):
            rows.append(dict(re.findall(r"(\w+)=([^,]*)", line)))
    return rows


# ---------------------------------------------------------------- state saved and restored

class State:
    def __init__(self):
        self.stay_on = sh("settings get global stay_on_while_plugged_in").strip()
        self.listener_before = LISTENER.split("/")[1] in sh("settings get secure enabled_notification_listeners")
        self.idle_before = PKG in sh("dumpsys deviceidle whitelist")
        self.muted = "volume is 0 " in sh("cmd media_session volume --stream 3 --get")
        self.media: list[str] = []      # device paths pushed
        self.saved_ids: list[str] = []  # MediaStore ids of files the app saved

    def restore(self):
        sh(f"settings put global stay_on_while_plugged_in {self.stay_on or 0}")
        sh("dumpsys battery reset")
        if self.muted:
            sh("cmd audio set-volume 3 0")
        if not self.listener_before:
            sh(f"cmd notification disallow_listener {LISTENER}")
        for i in self.saved_ids:
            sh(f"content delete --uri content://media/external/audio/media/{i}")
        for p in self.media:
            sh(f"rm -f '{p}'")
            sh(f"content delete --uri content://media/external/file --where \"_data='{p}'\"")
        sh(f"am force-stop {PKG}")
        sh(f"pm clear {PKG}")  # leave a fresh app behind, as we found it after install
        if not self.idle_before:
            sh(f"cmd deviceidle whitelist -{PKG}")


STATE: State


def push_media(local: Path, name: str) -> str:
    dest = f"{DEVICE_MEDIA}/{name}"
    adb("push", str(local), dest)
    STATE.media.append(dest)
    sh(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://{dest}")
    return dest


def media_id(name: str, table="audio/media") -> str:
    def q():
        out = sh(f"content query --uri content://media/external/{table} --projection _id "
                 f"--where \"_display_name='{name}'\"")
        m = re.search(r"_id=(\d+)", out)
        return m.group(1) if m else None
    return wait(q, 15, what=f"{name} in MediaStore")


# ---------------------------------------------------------------- steps

INTRO_PAGES = 10


def step_launch():
    t = device_time()
    open_app()
    wait_text(f"01 / {INTRO_PAGES:02} · Welcome", 10)
    expect_frames(t, min_frames=10, min_lit=5, what="introduction plays on the matrix")


def walk_intro():
    for _ in range(INTRO_PAGES - 1):
        tap("Next", scroll=False)
    tap("Get started", scroll=False)


def step_small_intro():
    """The introduction again, as a Phone (4a) Pro shows it."""
    tap("Settings", scroll=False)
    t = device_time()
    tap("Show the introduction")
    wait_text(f"01 / {INTRO_PAGES:02} · Welcome", 10)
    expect_frames(t, min_frames=10, min_lit=5, what="introduction plays on the matrix")
    walk_intro()
    wait(on_home, 10, what="Home after the introduction")


def step_intro():
    began = device_time()
    walk_intro()
    wait_text("Glyph Matrix ready", 10, contains=True)
    nodes = dump()
    for t in ("System", "Music visualizer", "Call lights", "Notification lights", "Battery lights"):
        expect(find(t, nodes), f"Home has no '{t}'")
    # Tools sit below the lights: Glyph Toys, then Live animation.
    scroll_to("Glyph Toys")
    scroll_to("Live animation")
    # A frame after the hand-back (the introduction still sliding away) would keep the phone's own lights hidden.
    back_at = [at for at, line in LOG.lines(began) if "App matrix handed back" in line]
    expect(back_at, "the matrix wasn't handed back after the introduction")
    late = LOG.frames(back_at[-1] + 0.1, APP_LIGHT)
    expect(not late and not LOG.has(back_at[-1], "app: frame rejected"), "the introduction drew again after the hand-back")


def step_permissions():
    for p in ("RECORD_AUDIO", "POST_NOTIFICATIONS"):
        sh(f"pm grant {PKG} android.permission.{p}")
    sh(f"cmd deviceidle whitelist +{PKG}")


def play_in_player(mid: str):
    uri = f"content://media/external/audio/media/{mid}"
    acts = sh(f"cmd package query-activities --brief -a android.intent.action.VIEW -d {uri} -t audio/x-wav")
    comps = [l.strip() for l in acts.splitlines() if "/" in l and not l.strip().startswith("priority")]
    expect(comps, "no app on the phone can play a WAV file")
    pref = [c for c in comps if c.startswith("com.google.android.apps.nbu.files")] or comps
    sh(f"am start -a android.intent.action.VIEW -d {uri} -t audio/x-wav -n {pref[0]} "
       f"--grant-read-uri-permission")


def step_music():
    go_home_screen()
    mid = media_id("glyphiq-e2e-song.wav")
    tap_node(card_switch("Music visualizer"))
    wait(lambda: service_running(".live.LiveVisualizerService"), 6, what="visualizer service")
    tap("Music visualizer")
    wait_text("On · waiting for music", 8)
    t = device_time()
    play_in_player(mid)  # Glyphiq is now in the background
    fr = expect_frames(t, min_frames=60, min_lit=10 if SMALL else 30, distinct=30, timeout=10,
                       what="visualizer follows music with the app in the background")
    print(f"      {len(fr)} frames, up to {max(f[2] for f in fr)} LEDs lit")
    wait(lambda: LOG.has(t, r"LiveVisualizer.*Music stopped"), 25, what="'Music stopped' after the song")
    open_app()
    tap("Stop")
    wait(lambda: not service_running(".live.LiveVisualizerService"), 6, what="visualizer to stop")
    back()


def step_animation():
    go_home_screen()
    tap("Live animation")
    wait_text("Not playing", 8)
    tap("Start", scroll=False)
    wait_text("Playing on the back", 6)
    sh("input keyevent HOME")
    time.sleep(1.5)
    t = device_time()
    expect(service_running(".show.GlyphShowService"), "animation service isn't running")
    expect_frames(t, min_frames=45, min_lit=1, distinct=5, timeout=6,
                  what="animation keeps playing with the app closed")
    open_app()
    tap("Stop", scroll=False)
    wait(lambda: not service_running(".show.GlyphShowService"), 6, what="animation to stop")
    back()


def step_notifications():
    sh(f"cmd notification allow_listener {LISTENER}")
    go_home_screen()
    tap("Notification lights")
    if on_screen("Got it"):
        tap("Got it", scroll=False)
    wait_text("Try it", 6)
    t = device_time()
    tap("Try it", scroll=False)
    expect_frames(t, min_frames=20, min_lit=1, what="'Try it' plays the look")
    time.sleep(4)
    tap("All apps")
    tap("Only with the screen off")  # on by default: test with the screen on
    for _ in range(10):
        swipe(up=False)
    tap("A light for the apps, people and words you pick")
    wait_text("On · all apps", 6)
    sh("input keyevent HOME")
    time.sleep(3)
    t = device_time()
    sh('cmd notification post -t "Glyphiq E2E" glyphiq-e2e "A test notification from the end-to-end test"')
    expect_frames(t, min_frames=20, min_lit=1, timeout=6, what="a real notification lights the matrix")
    expect(LOG.has(t, r"Triggers.*Notification light"), "listener didn't log a notification light")
    # Off again, so the battery step's lights are only the battery's.
    time.sleep(4)
    open_app()
    for _ in range(10):
        swipe(up=False)
    tap("A light for the apps, people and words you pick")
    wait_text("Off", 6)
    back()


def step_calls():
    go_home_screen()
    tap("Call lights")
    if on_screen("Got it"):
        tap("Got it", scroll=False)
    wait_text("Try it", 6)
    t = device_time()
    tap("Try it", scroll=False)
    expect_frames(t, min_frames=30, min_lit=1, distinct=5, what="call light 'Try it'")
    # Else the phone's own lights (its timer, Flip to Glyph) stay hidden.
    wait(lambda: LOG.has(t, r"GlyphMatrix.*App matrix handed back"), 30, what="the matrix handed back after the light")
    back()


GLYPH_TIMER = "com.nothing.glyph/.feature.timer.dialog.GlyphTimerDialogActivity"


def expect_timer_light(what: str, ours):
    """Nothing's Glyph Timer runs, [ours] happens, we leave the app: the timer must have the matrix to itself again."""
    sh("input keyevent HOME")
    sh(f"am start -n {GLYPH_TIMER}")
    time.sleep(1.5)
    x, y = wait(lambda: find("Start"), 6, what="Nothing's Glyph Timer (is one running already?)").center
    sh(f"input tap {x} {y}")
    time.sleep(1)
    sh("input keyevent BACK")
    try:
        ours()
        sh("input keyevent HOME")
        time.sleep(3)
        t = device_time()
        expect_frames(t, light=TIMER_LIGHT, min_frames=20, timeout=5, what=f"Nothing's timer after {what}")
        expect(not LOG.frames(t, APP_LIGHT), f"{what}: our light still covers Nothing's timer")
        print(f"      Nothing's timer shows after {what}")
    finally:
        # Reset: it moves all the time, so the screen can't be read; the button is left of Start's place.
        sh(f"am start -n {GLYPH_TIMER}")
        time.sleep(1.5)
        sh(f"input tap {int(size()[0] * 0.3)} {y - 30}")
        time.sleep(1)
        sh("input keyevent BACK")


def expect_room_for_flip():
    """Flip to Glyph silences the ringer: a lasting light must let go for its symbol, then come back (its symbol needs a real flip)."""
    modes = re.findall(r"Ringer mode: RINGER_MODE_(\w+)", sh("dumpsys audio"))
    expect(not modes or modes[-1] == "NORMAL", "turn the ringer on: Flip to Glyph can't be tried on a silent phone")
    t = device_time()
    try:
        sh("cmd audio set-ringer-mode SILENT")
        wait(lambda: LOG.has(t, "Ringer silenced"), 5, what="the ringer change")
        time.sleep(2)
        # Judged by the log's own times: reading a long log takes seconds, and ours is back after 2.
        gone = [at for at, line in LOG.lines(t) if "App matrix handed back" in line]
        expect(gone, "the matrix wasn't handed back for Flip to Glyph")
        expect(not [f for f in LOG.frames(gone[0] + 0.1, APP_LIGHT) if f[0] < gone[0] + 1.6], "our light still covers Flip to Glyph")
        time.sleep(1)
        expect_frames(device_time(), distinct=5, what="our light after Flip to Glyph")
    finally:
        sh("cmd audio set-ringer-mode NORMAL")
    print("      a lasting light makes room for Flip to Glyph")


def step_own_lights():
    """The phone's own lights come back after ours (a store review: hidden until Glyphiq was force stopped)."""
    go_home_screen()
    if not card_switch("Music visualizer").checked:
        tap_node(card_switch("Music visualizer"))
    wait(lambda: service_running(".live.LiveVisualizerService"), 6, what="visualizer service")

    def a_light():
        step_calls()
        time.sleep(1)
    expect_timer_light("a light over a visualizer waiting for music", a_light)
    go_home_screen()
    tap_node(card_switch("Music visualizer"))
    open_developer()
    tap("Row sweep")

    def a_page():
        t = device_time()
        open_app()
        expect_frames(t, min_frames=2, what="the page's test pattern")
    expect_timer_light("leaving a page that draws on the back", a_page)

    sh(f"cmd notification allow_listener {LISTENER}")

    go_home_screen()
    tap("Live animation")
    wait_text("Not playing", 8)
    tap("Start", scroll=False)
    wait_text("Playing on the back", 6)
    try:
        expect_timer_light("a Live animation makes room", lambda: None)
        t = device_time()
        expect_frames(t, distinct=5, what="the Live animation after Nothing's timer")
        expect_room_for_flip()
    finally:
        go_home_screen()
        tap("Live animation")
        tap("Stop", scroll=False)
        back()

    def progress_switch():
        go_home_screen()
        tap("Progress indicators")
        if on_screen("Got it"):
            tap("Got it", scroll=False)
        tap("A gauge on the back while", contains=True)
    progress_switch()
    try:
        expect_timer_light("turning Progress indicators on", lambda: None)
    finally:
        progress_switch()
        go_home_screen()


CLOCK, STORE, MAPS = "com.google.android.deskclock", "com.android.vending", "com.google.android.apps.maps"
STORE_APP = "com.google.android.apps.cultural"  # a small Google app, installed and removed again (only if it isn't there)
DOWNLOAD = "glyphiq-e2e.bin"


def installed(pkg: str) -> bool:
    return f"package:{pkg}\n" in sh(f"pm list packages {pkg}")


def progress_light(what: str, start, timeout: float, min_distinct=4, stop=None):
    """[start] puts a real app's progress under way: our light must come, move and say it is done, or go when [stop] ends it early."""
    t = device_time()
    start()
    sh("input keyevent HOME")
    wait(lambda: LOG.has(t, "Progress: shown"), 25, what=f"the light for {what}")
    fr = expect_frames(t, min_frames=min_distinct, min_lit=5, distinct=min_distinct, timeout=timeout, what=what)
    if stop:
        stop()
    wait(lambda: LOG.has(t, "Progress: over" if stop else "Progress: done"), timeout, what=f"the light to {'go' if stop else 'say done'} with {what}")
    time.sleep(3)  # the tick plays to its end
    print(f"      {what}: {len({f[3] for f in LOG.frames(t, APP_LIGHT)})} different frames, first {fr[0][0] - t:.1f} s after the start")


def slow_file():
    """Serves a file to the phone over the cable, about 10 s long: a download that needs no internet."""
    class Handler(http.server.BaseHTTPRequestHandler):
        def log_message(self, *_):
            pass

        def do_GET(self):
            if self.path != f"/{DOWNLOAD}":
                return self.send_error(404)
            self.send_response(200)
            for k, v in (("Content-Type", "application/octet-stream"), ("Content-Length", "4000000"),
                         ("Content-Disposition", f"attachment; filename={DOWNLOAD}")):
                self.send_header(k, v)
            self.end_headers()
            try:
                for _ in range(40):
                    self.wfile.write(bytes(100_000))
                    time.sleep(0.25)
            except OSError:
                pass  # the browser asked twice and dropped one

    server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Handler)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    return server


def progress_timer():
    try:
        progress_light("a timer", lambda: sh(
            "am start -a android.intent.action.SET_TIMER --ei android.intent.extra.alarm.LENGTH 12 "
            f"--es android.intent.extra.alarm.MESSAGE glyphiq-e2e --ez android.intent.extra.alarm.SKIP_UI true -p {CLOCK}"),
            timeout=20, min_distinct=8)
    finally:
        dismiss()


def dismiss():
    """Stops the timer that rings (only a finished one, so never one of the owner's)."""
    sh(f"am start -a android.intent.action.DISMISS_TIMER -p {CLOCK}")


def progress_download():
    m = re.findall(r"^(\S+)/", sh("cmd package resolve-activity --brief -a android.intent.action.VIEW -d http://example.com"), re.M)
    browser = m[-1] if m else ""
    if "POST_NOTIFICATIONS: granted=true" not in sh(f"dumpsys package {browser}"):
        return print("      skipped the download: the default browser may not post notifications")
    server = slow_file()
    port = server.server_address[1]
    path = f"/storage/emulated/0/Download/{DOWNLOAD}"
    adb("reverse", f"tcp:{port}", f"tcp:{port}")

    def start():
        sh(f"am start -a android.intent.action.VIEW -d http://127.0.0.1:{port}/{DOWNLOAD} -p {browser}")
        tap("Download", scroll=False, timeout=12)
    try:
        progress_light("a browser download", start, timeout=20)
    finally:
        adb("reverse", "--remove", f"tcp:{port}", check=False)
        server.shutdown()
        sh(f"rm -f {path}; content delete --uri content://media/external/file --where \"_data='{path}'\"")


def progress_store():
    if installed(STORE_APP):
        return print("      skipped the Play Store: its test app is already on the phone")

    def start():
        sh(f"am start -a android.intent.action.VIEW -d 'market://details?id={STORE_APP}' -p {STORE}")
        tap("Install", scroll=False, timeout=15)
    try:
        progress_light("a Play Store install", start, timeout=60)
        wait(lambda: installed(STORE_APP), 30, what="the Play Store to finish")
    finally:
        sh(f"pm uninstall {STORE_APP}")


def progress_maps():
    """A real journey from here. Location goes on for it if it is off, and back off after."""
    if not installed(MAPS):
        return print("      skipped directions: no Google Maps")
    was_on = "true" in sh("cmd location is-location-enabled")
    try:
        sh("cmd location set-location-enabled true")
        # It barely moves indoors: the light and its first turn are what counts.
        progress_light("directions", lambda: (sh(
            f"am start -a android.intent.action.VIEW -d 'google.navigation:q=Bengaluru+Airport' -p {MAPS}"), time.sleep(8)),
            timeout=20, min_distinct=1, stop=lambda: sh(f"am force-stop {MAPS}"))
    finally:
        sh(f"am force-stop {MAPS}")
        if not was_on:
            sh("cmd location set-location-enabled false")


def step_progress():
    """Progress indicators with real apps: a timer, a browser download, a Play Store install and directions."""
    sh(f"cmd notification allow_listener {LISTENER}")
    go_home_screen()
    tap("Progress indicators")
    if on_screen("Got it"):
        tap("Got it", scroll=False)
    wait_text("Try it", 6)
    tap("A gauge on the back while", contains=True)
    expect("15 minutes" in scroll_to("After ", contains=True).text, "a stuck light doesn't go after 15 minutes")
    t = device_time()
    tap("Try it")
    expect_frames(t, min_frames=10, min_lit=5, distinct=5, what="'Try it' plays the gauge")
    # An app's own light effect: pick one for the Clock, then another.
    tap("Leave out")
    tap("Search apps", scroll=False)
    sh("input text Clock")
    for old, new in (("Default", "Hourglass"), ("Hourglass", "Digital")):
        tap(f"Effect: {old} ▾", scroll=False)
        tap("Choose an effect…", scroll=False)
        time.sleep(1)
        tap(new)
        wait_text(f"Effect: {new} ▾", 6)
    back()
    failed = []
    for part in (progress_timer, progress_download, progress_store, progress_maps):
        try:
            part()
        except Fail as e:  # the other apps still count
            failed.append(str(e))
        time.sleep(2)
    expect(not failed, "; ".join(failed))
    # Off again, so later steps see only their own lights.
    go_home_screen()
    tap("Progress indicators")
    tap("A gauge on the back while", contains=True)
    wait_text("Off ·", 6, contains=True)
    back()


def step_battery():
    go_home_screen()
    sw = card_switch("Battery lights")
    if not sw.checked:
        tap_node(sw)
    expect(card_switch("Battery lights").checked, "Battery lights switch didn't turn on")
    sh("input keyevent HOME")
    sh("dumpsys battery unplug")
    time.sleep(3)
    t = device_time()
    sh("dumpsys battery set ac 1")
    sh("dumpsys battery set status 2")
    toy = expect_frames(t, light=TOY_LIGHT, min_frames=5, timeout=5, what="Nothing's own charging light")
    ours = expect_frames(t, light=APP_LIGHT, min_frames=20, min_lit=1, timeout=10,
                         what="Glyphiq's charging light after Nothing's")
    delay = ours[0][0] - toy[0][0]
    print(f"      Nothing's light first, ours {delay:.1f} s later")
    expect(2.0 <= delay <= 6.0, f"ours started {delay:.1f} s after Nothing's (want about 3 s)")
    sh("dumpsys battery reset")
    open_app()
    go_home_screen()
    sw = card_switch("Battery lights")
    tap_node(sw)
    expect(not card_switch("Battery lights").checked, "Battery lights switch didn't turn off")


# Each toy's title on the Toys page and its service.
TOY_SERVICES = {  # in the Toys page's order
    "Battery": "BatteryToyService", "Clock": "ClockToyService", "Focus timer": "FocusToyService",
    "Bold clock": "BoldFaceToyService", "Slim clock": "SlimFaceToyService", "Dial clock": "DialFaceToyService",
    "Flip clock": "FlipFaceToyService", "Sweep clock": "SweepFaceToyService", "Day and date": "DateFaceToyService",
    "Time and battery": "BatteryFaceToyService", "Calendar": "CalendarFaceToyService",
    "Time and alarm": "AlarmFaceToyService", "Glance": "GlanceFaceToyService",
    "Now playing": "NowPlayingToyService", "Nod Dash": "DashToyService", "Tilt Dodge": "DodgeToyService",
    "Tilt Snake": "SnakeToyService", "Bug Zap": "ZapToyService", "Dice": "DiceToyService", "Coin flip": "CoinToyService",
}
# Without a Glyph Button (Phone (4a) Pro) only the always-on toys are offered.
BUTTON_ONLY = ("Focus timer", "Now playing", "Nod Dash", "Tilt Dodge", "Tilt Snake", "Bug Zap", "Dice", "Coin flip")


def toys() -> dict[str, str]:
    """The toys the app offers on this phone."""
    return {t: s for t, s in TOY_SERVICES.items() if not (SMALL and t in BUTTON_ONLY)}


def enabled_toys() -> set[str]:
    """Our toy services Nothing's toy manager can see (it lists only enabled ones), by class name."""
    out = sh("pm query-services --brief -a com.nothing.glyph.TOY")
    on = {l.strip().rsplit(".", 1)[-1] for l in out.splitlines() if l.strip().startswith(PKG + "/")}
    return on & set(toys().values())


def toy_count() -> int:
    return len(enabled_toys())


def step_toys():
    go_home_screen()
    scroll_to("Glyph Toys")
    before = enabled_toys()
    on = card_switch("Glyph Toys").checked
    expect(on == bool(before), f"{len(before)} toy services enabled, but the switch is {'on' if on else 'off'}")
    # The card's switch turns every toy off, or every toy on: end with all of them on.
    if on:
        tap_node(card_switch("Glyph Toys"))
        wait(lambda: toy_count() == 0, 6, what="no toy services enabled")
    tap_node(card_switch("Glyph Toys"))
    wait(lambda: toy_count() == len(toys()), 6, what=f"all {len(toys())} toy services enabled")
    tap("Glyph Toys")
    # Every toy has a Brightness slider (10–100 %): the first toy's Customise.
    tap("Customise")
    scroll_to("Brightness")
    _, level = percent_beside("Brightness")
    expect(level == 100, f"a fresh toy's Brightness is {level}%")
    # Each toy is listed; the ones that were off are switched off again (a toy's whole row toggles it).
    for _ in range(4):
        swipe(up=False)
    for title, service in toys().items():
        scroll_to(title)
        if service not in before:
            tap(title)
    wait(lambda: enabled_toys() == before, 6, what="toys back as they were")
    back()


def composer_flow(tab: str, start: str, file_name: str, video=False) -> tuple[str, int]:
    go_home_screen()
    tap("Sounds")
    wait_text("Create from a song", 6)
    tap(tab, scroll=False)
    tap(start, scroll=False)
    wait(lambda: "documentsui" in focus(), 8, what="the file picker")
    time.sleep(1)
    # It opens where it was last, and searches only there: go to all audio, or all videos.
    tap("Show roots", scroll=False)
    time.sleep(1.2)
    tap("Videos" if video else "Audio", scroll=False)
    time.sleep(2.5)
    s = find("Search")
    expect(s, "picker has no Search")
    tap_node(s)
    time.sleep(2)  # letters typed before the box is ready crash the Files app
    sh(f"input text {Path(file_name).stem}")
    time.sleep(1)
    sh("input keyevent ENTER")  # closes the keyboard, so the result stays where it is
    time.sleep(2.5)
    tap(file_name, scroll=False, timeout=10)
    wait(lambda: PKG in focus(), 10, what="back in Glyphiq after picking")
    use = wait(lambda: find("Use this part", contains=True), 30, what="the Trim step")
    m = re.search(r"([\d.]+) s", use.text)
    tap_node(use)
    if video:
        wait_text("Frame the picture", 20)
        tap_node(scroll_to("Use this framing", max_swipes=8))
    wait_text("LEDs lit", 40, contains=True)  # the Lights step (songs and videos)
    save = scroll_to("Save ", contains=True, max_swipes=14)
    t0 = int(device_time()) - 5
    tap_node(save)
    wait_text("Saved", 30, contains=True)
    rows = media_rows(f"date_added>{t0}")
    rows = [r for r in rows if r.get("_display_name", "").endswith(".ogg")]
    expect(rows, "no saved .ogg in MediaStore")
    r = rows[-1]
    STATE.saved_ids.append(r["_id"])
    return r, float(m.group(1)) if m else 0.0


def leave_composer():
    for _ in range(4):
        if on_screen("Create from a song"):
            return
        back()
        if on_screen("Discard"):
            tap("Discard", scroll=False)


def step_ringtone():
    r, secs = composer_flow("Ringtones", "Create from a song", "glyphiq-e2e-song.wav")
    expect(r["relative_path"] == "Ringtones/", f"saved in {r['relative_path']}")
    expect(r["is_ringtone"] == "1" and r["is_notification"] == "0", "not listed as a ringtone")
    rows, author = check_glyph_file(r["_id"], int(r["duration"]))
    print(f"      Ringtones/{r['_display_name']}: {int(r['duration']) / 1000:.1f} s, {rows} light rows, "
          f"AUTHOR {author // 1024} KB")
    leave_composer()


def step_notification_sound():
    r, secs = composer_flow("Notifications", "Create from a song", "glyphiq-e2e-song.wav")
    expect(r["relative_path"] == "Notifications/", f"saved in {r['relative_path']}")
    expect(r["is_notification"] == "1" and r["is_ringtone"] == "0", "not listed as a notification sound")
    expect(int(r["duration"]) <= 10_500, f"notification sound is {r['duration']} ms (cap 10 s)")
    rows, author = check_glyph_file(r["_id"], int(r["duration"]))
    print(f"      Notifications/{r['_display_name']}: {int(r['duration']) / 1000:.1f} s, {rows} light rows")
    leave_composer()


def step_video():
    r, secs = composer_flow("Ringtones", "Create from a video", "glyphiq-e2e-video.mp4", video=True)
    rows, author = check_glyph_file(r["_id"], int(r["duration"]))
    print(f"      video ringtone: {int(r['duration']) / 1000:.1f} s, {rows} light rows")
    leave_composer()


ENDS = "In, during and out"
CARDS = ["Look", "Music sync", "Timing", ENDS]  # after the effect's own "<Effect> settings"


def settings_cards() -> list[str]:
    """The settings cards of a light page, top to bottom (scrolls down through the page)."""
    for _ in range(6):
        swipe(up=False)
    seen: list[str] = []
    for _ in range(16):
        nodes = sorted(dump(), key=lambda n: n.t)
        for n in nodes:
            if (n.text.endswith(" settings") or n.text in CARDS) and n.text not in seen:
                seen.append(n.text)
        if find(ENDS, nodes) and len(seen) > 2:
            break
        swipe(up=True, slow=True)
    return seen


def expect_card_order(page: str):
    cards = settings_cards()
    own = [c for c in cards if c.endswith(" settings")]
    expect(own and cards[0] == own[0], f"{page}: the effect's own card isn't first ({cards})")
    shared = [c for c in cards if c in CARDS]
    expect(shared == sorted(shared, key=CARDS.index), f"{page}: cards out of order ({cards})")
    expect("Look" in shared and ENDS in shared, f"{page}: missing Look or {ENDS} ({cards})")
    print(f"      {page}: {' › '.join(cards)}")


def percent_beside(label: str) -> tuple[Node, int]:
    """A slider row's label and the percentage shown at its right."""
    nodes = dump()
    lab = find(label, nodes)
    expect(lab, f"no '{label}' slider")
    vals = [n for n in nodes if re.fullmatch(r"\d+%", n.text) and abs(n.t - lab.t) < 40]
    expect(vals, f"no value beside '{label}'")
    return lab, int(vals[0].text[:-1])


def step_events():
    """Screen lights: the cards, Brightness kept when the effect changes, Try it; Volume and torch: Try it."""
    go_home_screen()
    tap("Screen lights")
    if on_screen("Got it"):
        tap("Got it", scroll=False)
    wait_text("Try it", 6)
    expect_card_order("Screen lights")
    # Brightness about half, then the next effect: it stays (kept per light, not per effect).
    scroll_to("Brightness")
    for _ in range(2):  # the slider row fully in view
        if find("Brightness").t < size()[1] * 0.6:
            break
        swipe(up=True)
    lab, _ = percent_beside("Brightness")
    sh(f"input tap {int(size()[0] * 0.45)} {lab.b + 50}")
    time.sleep(0.8)
    _, level = percent_beside("Brightness")
    expect(level < 90, f"Brightness didn't move ({level}%)")
    for _ in range(12):
        if find("Next effect"):
            break
        swipe(up=False)
    tap_node(wait(lambda: find("Next effect"), 6, what="the effect picker's ›"))
    time.sleep(1)
    scroll_to("Brightness")
    _, after = percent_beside("Brightness")
    expect(after == level, f"Brightness went from {level}% to {after}% when the effect changed")
    print(f"      Brightness {level}% kept across effects")
    t = device_time()
    tap("Try it", scroll=False)
    expect_frames(t, min_frames=20, min_lit=1, what="Screen lights 'Try it'")
    time.sleep(3)
    back()
    go_home_screen()
    tap("Volume and torch")
    if on_screen("Got it"):
        tap("Got it", scroll=False)
    wait_text("Try it", 6)
    t = device_time()
    tap("Try it", scroll=False)
    # Nothing logs about 20 frames of it, the first and last of which may be dark (fading).
    expect_frames(t, min_frames=12, min_lit=1, distinct=3, what="Volume and torch 'Try it'")
    time.sleep(3)
    back()


# ---------------------------------------------------------------- smoothness (frame times, release build)

def gfx(reset=False) -> dict:
    out = sh(f"dumpsys gfxinfo {PKG}" + (" reset" if reset else ""))
    if reset:
        return {}
    def num(pat, cast=float):
        m = re.search(pat, out)
        return cast(m.group(1)) if m else 0
    return {"frames": num(r"Total frames rendered: (\d+)", int), "janky": num(r"Janky frames: (\d+)", int),
            "p90": num(r"90th percentile: (\d+)ms"), "p95": num(r"95th percentile: (\d+)ms"),
            "p99": num(r"99th percentile: (\d+)ms")}


# The most a smooth screen may show: janky frames (missed their deadline) and the 95th percentile frame time.
MAX_JANK = 0.05
MAX_P95_MS = 17
# Opening a screen composes it in one frame before its slide starts; Back reuses Home (kept composed).
MAX_SCREEN_CHANGE_P99_MS = 80


def measure(name: str, action, results: list):
    gfx(reset=True)
    action()
    g = gfx()
    share = g["janky"] / g["frames"] if g["frames"] else 0
    print(f"      {name}: {g['frames']} frames, {share:.1%} janky, 90/95/99th {g['p90']:.0f}/{g['p95']:.0f}/{g['p99']:.0f} ms")
    results.append((name, g, share))


def scroll_both_ways(n=6):
    for _ in range(n):
        swipe(up=True)
    for _ in range(n):
        swipe(up=False)


def step_smoothness():
    """Frame times while scrolling the busiest screens, changing screens and while a preview plays."""
    sh("settings put global window_animation_scale 1")
    # As after a store install: Play compiles the app's baseline profile at install; adb doesn't, so
    # compile from the profile the app installed at its first launch (else the code is interpreted).
    sh(f"am force-stop {PKG}")
    sh(f"cmd package compile -m speed-profile -f {PKG}")
    results: list = []
    if SMALL:
        simulate()
    go_home_screen()
    changes: list = []

    def open_and_back():
        for screen in ("Call lights", "Screen lights", "Glyph Toys", "Live animation", "Designs"):
            go_home_screen()
            tap(screen)
            time.sleep(1.5)
            if on_screen("Got it"):
                tap("Got it", scroll=False)
            back()
            time.sleep(1.5)

    measure("Screen changes (open and back)", open_and_back, changes)
    measure("Home, scrolling", lambda: scroll_both_ways(4), results)
    measure("Home, tab switch", lambda: [tap_node(next(n for n in dump() if n.desc == d)) or time.sleep(1)
                                         for d in ("Sounds", "Glyph", "Sounds", "Glyph")], results)
    tap("Glyph Toys")
    time.sleep(2)
    measure("Glyph Toys, scrolling", lambda: scroll_both_ways(8), results)
    back()
    go_home_screen()
    tap("Screen lights")
    if on_screen("Got it"):
        tap("Got it", scroll=False)
    time.sleep(1.5)
    measure("Screen lights, scrolling", lambda: scroll_both_ways(6), results)
    back()
    go_home_screen()
    tap("Live animation")
    time.sleep(1.5)
    measure("Live animation, preview playing", lambda: time.sleep(5), results)
    measure("Live animation, scrolling", lambda: scroll_both_ways(4), results)
    tap("See all", contains=True)
    time.sleep(3)
    measure("Effect picker, scrolling", lambda: scroll_both_ways(6), results)
    back()
    back()
    bad = [f"{n} ({share:.1%} janky, 95th {g['p95']:.0f} ms)" for n, g, share in results
           if g["frames"] >= 30 and (share > MAX_JANK or g["p95"] > MAX_P95_MS)]
    bad += [f"{n} (99th {g['p99']:.0f} ms)" for n, g, _ in changes if g["p99"] > MAX_SCREEN_CHANGE_P99_MS]
    expect(not bad, "not smooth: " + "; ".join(bad))


def step_settings():
    go_home_screen()
    s = find("Settings")
    expect(s, "no Settings gear on Home")
    tap_node(s)
    for t in ("Theme", "About"):
        scroll_to(t, contains=True)
    # Another home-screen icon and back: "Restart now" must reopen the app (Android closes the old task).
    for icon, alias in (("Flare", ".LauncherGalaxy"), ("Cube", ".LauncherGlyphiq")):
        go_home_screen()
        tap("Settings", scroll=False)
        tap(icon)
        tap("Restart now", scroll=False)
        time.sleep(4)
        expect(launcher().endswith(alias), f"the {icon} icon isn't the launcher's ({launcher()})")
        expect(PKG in focus(), f"the app didn't reopen after switching to {icon}")


def step_crashes():
    crash = adb("logcat", "-b", "crash", "-d", check=False)
    ours = [l for l in crash.splitlines() if PKG in l]
    expect(not ours, f"crash: {ours[0][:200] if ours else ''}")
    anr = [l for _, l in LOG.lines(0) if f"ANR in {PKG}" in l]
    expect(not anr, f"ANR: {anr[0][:200] if anr else ''}")


STEPS = [
    ("launch", step_launch), ("intro", step_intro), ("permissions", step_permissions),
    ("music", step_music), ("animation", step_animation), ("notifications", step_notifications),
    ("progress", step_progress), ("calls", step_calls), ("own-lights", step_own_lights), ("events", step_events), ("battery", step_battery), ("toys", step_toys),
    ("ringtone", step_ringtone), ("notification-sound", step_notification_sound), ("video", step_video),
    ("settings", step_settings), ("smoothness", step_smoothness), ("crashes", step_crashes),
]


# The lights, that they let go of the matrix, and one saved ringtone.
QUICK = {"music", "animation", "notifications", "calls", "own-lights", "progress", "ringtone"}


# ---------------------------------------------------------------- stop and resume

PID = OUT / "run.pid"
MUST = {"launch", "intro", "permissions", "crashes"}  # the app starts empty each time, so these run each time


class Progress:
    """What has passed on this APK, written after every step, so a stopped run loses only the step it was in."""

    def __init__(self, phone: str, apk: Path, resume: bool):
        self.path = OUT / f"progress-{phone}.json"
        self.apk = hashlib.sha256(apk.read_bytes()).hexdigest()
        self.steps: dict[str, list] = {}  # name: [passed, message]
        if resume:
            old = json.loads(self.path.read_text()) if self.path.exists() else sys.exit("Nothing to resume: start a run first.")
            if old["apk"] != self.apk:
                sys.exit("The app has changed since the stopped run, so what passed no longer counts. Start again without --resume.")
            self.steps = old["steps"]
        self.save()

    def save(self):
        OUT.mkdir(parents=True, exist_ok=True)
        new = self.path.with_suffix(".tmp")
        new.write_text(json.dumps({"apk": self.apk, "steps": self.steps}, indent=1))
        new.replace(self.path)  # whole or not at all, also when stopped in the middle

    def add(self, name: str, ok: bool, msg: str = ""):
        self.steps[name] = [ok, msg]
        self.save()

    def passed(self, name: str) -> bool:
        return self.steps.get(name, [False])[0]


def on_stop(*_):
    for sig in (signal.SIGINT, signal.SIGTERM):
        signal.signal(sig, signal.SIG_IGN)  # a second one must not cut the clean-up short
    print("\nStopping...", flush=True)
    raise KeyboardInterrupt


def stop_run():
    """Stop the run in another terminal and wait until the phone is as it was."""
    pid = int(PID.read_text()) if PID.exists() else 0
    if not pid or "e2e.py" not in subprocess.run(["ps", "-o", "command=", "-p", str(pid)], capture_output=True, text=True).stdout:
        sys.exit("No run to stop.")
    os.kill(pid, signal.SIGTERM)
    for _ in range(240):
        if not PID.exists():
            return print("Stopped, and the phone is yours. Go on later with --resume.")
        time.sleep(0.25)
    sys.exit("It is still cleaning up. Wait before using the phone.")


# ---------------------------------------------------------------- build and install

def gradle(*tasks: str):
    cmd = ["./gradlew", "-q", "-Dorg.gradle.java.installations.auto-detect=false",
           f"-Dorg.gradle.java.installations.paths={JAVA_HOME}", *tasks]
    env = dict(os.environ, JAVA_HOME=JAVA_HOME)
    r = subprocess.run(cmd, cwd=ROOT, env=env, capture_output=True, text=True)
    if r.returncode != 0:
        sys.exit("Build failed:\n" + "\n".join(l for l in (r.stdout + r.stderr).splitlines()
                                              if l.startswith("e:") or "FAILED" in l or "error" in l)[-3000:])


def release_apk(built: bool) -> Path:
    """The release APK just [built], or else the newest one there is, Android Studio's signed one included."""
    out = ROOT / "app/build/outputs/apk/release"
    unsigned = out / "app-release-unsigned.apk"
    found = [p for p in (out / "app-release.apk", unsigned, *([] if built else [ROOT / "app/release/app-release.apk"])) if p.exists()]
    if not found:
        sys.exit("No release APK. Run without --no-build, or make a signed one in Android Studio.")
    apk = max(found, key=lambda p: p.stat().st_mtime)
    # An old build would test code we no longer have.
    made = apk.stat().st_mtime
    newer = [p for d in ("app/src/main", "glyph-core/src/main") for p in (ROOT / d).rglob("*") if p.is_file() and p.stat().st_mtime > made]
    if newer and not built:
        sys.exit(f"{apk.relative_to(ROOT)} is older than the code ({newer[0].name} and {len(newer) - 1} more changed since). Build it again.")
    if apk != unsigned:
        return apk
    sdk = Path.home() / "Library/Android/sdk/build-tools"
    apksigner = sorted(sdk.glob("*/apksigner"), key=lambda p: [int(x) for x in re.findall(r"\d+", p.parent.name)])
    if not apksigner:
        sys.exit("apksigner not found in the Android SDK build-tools")
    key = Path.home() / ".android/debug.keystore"
    if not key.exists():
        sys.exit("No ~/.android/debug.keystore: build any debug app once, or add a release signing config")
    OUT.mkdir(parents=True, exist_ok=True)
    dst = OUT / "app-release-e2e.apk"
    subprocess.run([str(apksigner[-1]), "sign", "--ks", str(key), "--ks-pass", "pass:android",
                    "--ks-key-alias", "androiddebugkey", "--out", str(dst), str(unsigned)],
                   check=True, capture_output=True, env=dict(os.environ, JAVA_HOME=JAVA_HOME))
    return dst


def install(apk: Path):
    r = subprocess.run([ADB, "install", "-r", str(apk)], capture_output=True, text=True)
    if r.returncode != 0 and "INSTALL_FAILED_UPDATE_INCOMPATIBLE" in (r.stdout + r.stderr):
        print("  The installed Glyphiq has another signature: uninstalling it first.")
        adb("uninstall", PKG, check=False)
        r = subprocess.run([ADB, "install", str(apk)], capture_output=True, text=True)
    if r.returncode != 0:
        sys.exit(f"Install failed: {(r.stdout + r.stderr).strip()[-500:]}")


# ---------------------------------------------------------------- main

def preflight():
    devs = [l for l in adb("devices").splitlines()[1:] if l.strip().endswith("device")]
    if len(devs) != 1:
        sys.exit("Connect exactly one phone over adb (and allow USB debugging).")
    dev = sh("getprop ro.product.device").strip()
    if dev != "Metroid":
        print(f"  Warning: this is '{dev}', not a Phone (3) (Metroid). Matrix checks will fail.")
    if "mWakefulness=Awake" not in sh("dumpsys power | grep mWakefulness="):
        sys.exit("Wake the phone and unlock it first.")
    if "isKeyguardShowing=true" in sh("dumpsys window | grep isKeyguardShowing"):
        sys.exit("Unlock the phone first (the script never unlocks it).")
    if "mCallState=0" not in sh("dumpsys telephony.registry | grep mCallState") and \
            "mCallState" in sh("dumpsys telephony.registry | grep mCallState"):
        sys.exit("A call is in progress.")
    if not SONG.exists():
        print("  Making the test song (MusicSyncTest)...")
        gradle(":glyph-core:test", "--tests", "com.glyphiq.core.MusicSyncTest")
    if not VIDEO.exists():
        sys.exit(f"Missing {VIDEO}")


def main():
    global LOG, STATE, SMALL
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--yes", action="store_true", help="don't ask before wiping Glyphiq's data on the phone")
    ap.add_argument("--no-build", action="store_true", help="install the last release build")
    ap.add_argument("--only", help="comma-separated step names (launch and intro always run)")
    ap.add_argument("--quick", action="store_true", help="only the steps in QUICK")
    ap.add_argument("--phone", choices=["3", "4a-pro"], default="3", help="4a-pro: simulate a Phone (4a) Pro")
    ap.add_argument("--resume", action="store_true", help="go on with the run that was stopped (same APK, same --phone)")
    ap.add_argument("--stop", action="store_true", help="stop the run in another terminal")
    args = ap.parse_args()
    if args.stop:
        return stop_run()
    args.no_build |= args.resume
    if args.phone == "4a-pro":
        SMALL = True
        STEPS.insert(3, ("small-intro", step_small_intro))

    preflight()
    if not args.yes:
        a = input("This wipes Glyphiq's settings on the phone (before and after the run). Continue? [y/N] ")
        if a.strip().lower() != "y":
            sys.exit("Stopped.")
    if not args.no_build:
        print("Building the release APK...")
        gradle(":app:assembleRelease")
    apk = release_apk(built=not args.no_build)
    print(f"Installing {apk.relative_to(ROOT)}...")
    progress = Progress(args.phone, apk, args.resume)
    install(apk)

    STATE = State()
    sh("settings put global stay_on_while_plugged_in 7")
    sh(f"am force-stop {PKG}")
    sh(f"pm clear {PKG}")
    sh(f"pm revoke {PKG} android.permission.RECORD_AUDIO")
    LOG = Log()
    push_media(SONG, "glyphiq-e2e-song.wav")
    push_media(VIDEO, "glyphiq-e2e-video.mp4")

    only = set(args.only.split(",")) if args.only else QUICK if args.quick else None
    began = time.time()
    results = []
    stopped = None
    try:
        for sig in (signal.SIGINT, signal.SIGTERM):
            signal.signal(sig, on_stop)
        PID.write_text(str(os.getpid()))
        if STATE.muted:
            sh("cmd audio set-volume 3 10")  # tenths of a step on Nothing OS: the lowest one
            expect("volume is 0 " not in sh("cmd media_session volume --stream 3 --get"), "couldn't unmute the media volume")
        for name, fn in STEPS:
            if name not in MUST and (only and name not in only or args.resume and progress.passed(name)):
                continue
            stopped = name
            print(f"- {name}")
            start, reads, reading = time.time(), *READS
            try:
                if SMALL and name not in MUST:
                    simulate()
                fn()
                results.append((name, True, ""))
                progress.add(name, True)
                print(f"  PASS ({time.time() - start:.0f} s, {READS[1] - reading:.0f} s of it reading the screen {READS[0] - reads} times)")
            except Exception as e:  # keep going: one broken feature shouldn't hide the rest
                msg = str(e) if isinstance(e, Fail) else f"{type(e).__name__}: {e}"
                results.append((name, False, msg))
                progress.add(name, False, msg)
                print(f"  FAIL: {msg}")
                if not isinstance(e, Fail):
                    traceback.print_exc()
                screenshot(f"fail-{name}")
                try:
                    sh("input keyevent HOME")
                    go_home_screen()
                except Exception:
                    pass
            stopped = None
    except KeyboardInterrupt:
        try:
            step_crashes()  # its log ends here, so look now
        except Exception as e:
            results.append(("crashes", False, str(e)))
            progress.add("crashes before a stop", False, str(e))
    finally:
        print("Restoring the phone...", flush=True)
        try:
            LOG.stop()
        finally:
            try:
                STATE.restore()
            finally:
                PID.unlink(missing_ok=True)

    failed = [r for r in results if not r[1]]
    print()
    print(f"{len(results) - len(failed)} of {len(results)} steps passed in {(time.time() - began) / 60:.0f} min, {READS[1] / 60:.0f} of them reading the screen.")
    for name, _, msg in failed:
        print(f"  FAILED {name}: {msg}")
    if args.resume:
        print(f"All parts together: {sum(ok for ok, _ in progress.steps.values())} of {len(progress.steps)} steps passed.")
        for name, (ok, msg) in progress.steps.items():
            if not ok and name not in {n for n, *_ in failed}:
                print(f"  FAILED {name} (an earlier part): {msg}")
        failed += [n for n, (ok, _) in progress.steps.items() if not ok]
    if stopped:
        left = [n for n, _ in STEPS if n not in MUST and not progress.passed(n) and (not only or n in only)]
        same = "".join(f" {flag}" for flag, on in ((f"--only {args.only}", args.only), ("--quick", args.quick), ("--phone 4a-pro", SMALL)) if on)
        print(f"Stopped in: {stopped}. Left: {', '.join(left) or 'only the crash check'}.\nGo on with: ./scripts/e2e.py --resume{same}")
        sys.exit(130)
    if failed:
        print(f"Screenshots and the log are in {OUT.relative_to(ROOT)}/.")
    print("Not covered (check by hand): how the lights look, nod/tilt games, a real call, WhatsApp messages.")
    print('Swipe away the "Glyphiq E2E" test notification.')
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    main()
