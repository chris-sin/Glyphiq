#!/usr/bin/env python3
"""UI smoothness check on a real phone: frame stats per screen, from Android's own `dumpsys gfxinfo`.

Install the build to measure first (judge smoothness on a release build: debug builds are much slower), unlock
the phone, then:

  ./scripts/perf.py              # every scenario
  ./scripts/perf.py home toys    # some of them

Each scenario starts from Home, resets the app's frame stats, plays a fixed set of gestures and prints frames
drawn, frames that missed their deadline, and frame-time percentiles. It doesn't change any settings, but it does
open and close screens and pages (it never turns anything on).
"""
import importlib.util
import re
import sys
import time
from pathlib import Path

spec = importlib.util.spec_from_file_location("e2e", Path(__file__).with_name("e2e.py"))
e2e = importlib.util.module_from_spec(spec)
spec.loader.exec_module(e2e)
sh, tap, find, dump, back, swipe = e2e.sh, e2e.tap, e2e.find, e2e.dump, e2e.back, e2e.swipe
PKG = e2e.PKG


def stats() -> dict:
    out = sh(f"dumpsys gfxinfo {PKG}")
    s = {}
    for key, pat in {
        "frames": r"Total frames rendered: (\d+)",
        "janky": r"Janky frames: (\d+) \(([\d.]+)%\)",
        "p50": r"50th percentile: (\d+)ms", "p90": r"90th percentile: (\d+)ms",
        "p95": r"95th percentile: (\d+)ms", "p99": r"99th percentile: (\d+)ms",
        "missed_vsync": r"Number Missed Vsync: (\d+)", "slow_ui": r"Number Slow UI thread: (\d+)",
        "slow_draw": r"Number Slow issue draw commands: (\d+)", "deadline": r"Number Frame deadline missed: (\d+)",
        "gpu_p90": r"50th gpu percentile: (\d+)ms",
    }.items():
        m = re.search(pat, out)
        if m:
            s[key] = (int(m.group(1)), float(m.group(2))) if key == "janky" else int(m.group(1))
    return s


def fling(up: bool, n: int = 1, fast=True):
    w, h = e2e.size()
    x = int(w * 0.93)
    a, b = int(h * 0.8), int(h * 0.3)
    for _ in range(n):
        sh(f"input swipe {x} {a if up else b} {x} {b if up else a} {120 if fast else 400}")
        time.sleep(0.9)


def home():
    e2e.go_home_screen()


# ------------------------------------------------------------ scenarios: (name, what it does)

def sc_home():
    home()
    fling(True, 3); fling(False, 3); fling(True, 2, fast=False); fling(False, 2, fast=False)


def sc_tabs():
    home()
    for _ in range(4):
        tap("Sounds", scroll=False); time.sleep(0.8)
        n = next(n for n in dump() if n.desc == "Glyph"); e2e.tap_node(n); time.sleep(0.8)


def sc_open_close():
    home()
    for title in ("Music visualizer", "Live animation", "Call lights", "Battery lights"):
        tap(title, scroll=False); time.sleep(1.2)
        back(); time.sleep(1.2)


def sc_toys():
    home()
    tap("Glyph Toys"); time.sleep(1.5)
    fling(True, 8, fast=False); fling(False, 8)


def sc_customise():
    home()
    tap("Glyph Toys"); time.sleep(1.5)
    for _ in range(3):
        tap("Customise", scroll=False); time.sleep(1.0)
        tap("Customise", scroll=False); time.sleep(1.0)


def sc_visualizer_page():
    home()
    tap("Music visualizer", scroll=False); time.sleep(1.5)
    fling(True, 4, fast=False); fling(False, 4)


def sc_effect_sheet():
    home()
    tap("Live animation", scroll=False); time.sleep(1.5)
    tap("See all 44 effects", contains=False); time.sleep(1.5)
    fling(True, 5, fast=False); fling(False, 5)
    sh("input keyevent BACK"); time.sleep(1)


def sc_notification_page():
    home()
    tap("Notification lights", scroll=False); time.sleep(1.5)
    if find("Got it"):
        tap("Got it", scroll=False)
    fling(True, 5, fast=False); fling(False, 5)


SCENARIOS = {
    "home": (sc_home, "Home: scroll down and up, hero preview running"),
    "tabs": (sc_tabs, "Home: switch Glyph / Sounds tabs 8 times"),
    "screens": (sc_open_close, "Open and close 4 screens (slide transitions)"),
    "toys": (sc_toys, "Glyph Toys: scroll through 10 live previews"),
    "customise": (sc_customise, "Glyph Toys: open and close Customise 3 times"),
    "visualizer": (sc_visualizer_page, "Music visualizer page: scroll (pinned preview shrinks)"),
    "effects": (sc_effect_sheet, "Effect picker sheet: open, scroll 44 tiles, close"),
    "notifications": (sc_notification_page, "Notification lights page: scroll"),
}


def main():
    names = sys.argv[1:] or list(SCENARIOS)
    e2e.open_app()
    print(f"{'scenario':14} {'frames':>6} {'janky':>11} {'p50':>4} {'p90':>4} {'p95':>4} {'p99':>4} "
          f"{'deadline':>8} {'slowUI':>6}  what")
    for name in names:
        fn, what = SCENARIOS[name]
        try:
            home()
            sh(f"dumpsys gfxinfo {PKG} reset")
            fn()
            s = stats()
            j = s.get("janky", (0, 0.0))
            print(f"{name:14} {s.get('frames', 0):6d} {j[0]:5d} ({j[1]:4.1f}%) {s.get('p50', 0):3d}ms "
                  f"{s.get('p90', 0):3d}ms {s.get('p95', 0):3d}ms {s.get('p99', 0):3d}ms "
                  f"{s.get('deadline', 0):8d} {s.get('slow_ui', 0):6d}  {what}")
        except Exception as ex:
            print(f"{name:14} FAILED: {ex}")
    home()


if __name__ == "__main__":
    main()
