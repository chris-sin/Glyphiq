#!/usr/bin/env python3
"""Packs real matrix loops for the website and the store art: web/lights/<name>.bin

Run after ./gradlew exportGlyphPreviews:  python3 scripts/make-web-lights.py
The tilt games (snake, dodge, zap) are played and written by glyph-core's WebGamesTest instead.
A file is frames at 15 a second, each the Phone (3)'s 489 LEDs in reading order, 4 bits an LED
(0 = unlit, 15 = full, the first LED in the high half; 245 bytes a frame). web/lights.js draws them.
"""
import json
import subprocess
from math import hypot
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC, OUT = ROOT / "build/glyph-previews/23112", ROOT / "web/lights"
FPS, SECONDS, CELLS = 15, 6, 27  # the exported picture: 25 LEDs and one cell of padding on each side
LEDS = [(y + 1) * CELLS + x + 1 for y in range(25) for x in range(25) if hypot(x - 12, y - 12) <= 12.5]

EFFECTS = """spectrum spiral kaleidoscope slime trace apartments searchlights sunburst mirror-bars equalizer night-city night-city-2 fireworks-2 fireworks-3 warp warp-2 synthwave
sunset-drive turntable mixtape vu-meter lava-lamp disco-ball oscilloscope wireframe boombox tomoe iris-eye slit-eye
pinwheel-eye ripple-eye spiral-eye radar scanner halo rain letter-rain pixel-pet heartbreak bubbles
cover-spin late-train neon-sign op-art starfield text-big-scroll ripple
cool-face dance-pair dragon-eye plasma-ball sound-circle wheel-turbine trend-duck trend-frog trend-planet trend-rocket trend-t-rex trend-ufo
christmas-tree diwali-diya easter-bunny eid-lantern halloween-pumpkin hanukkah-menorah holi-splash lunar-new-year-lion mid-autumn-rabbit
new-year-cheers new-year-countdown sankranti-kites valentine-rose
flag-india flag-usa flag-uk flag-japan flag-canada flag-sweden""".split()
SCENES = """pulse notify charging battery clock focus now-playing dash-demo dice coin
face-bold face-slim face-dial face-flip face-sweep face-date face-battery face-calendar face-alarm face-glance
call-orbit call-iris call-heartbeat call-card call-ripple call-vinyl
unlock-unlock-padlock unlock-sunrise lock-goodnight alarm-bell-swing volume-ring volume-vinyl torch-torch-bulb torch-campfire
shake-snow-globe in_call-call-voice
progress-digital progress-digital-minutes progress-digital-turn progress-download progress-end-tick""".split()


DESIGNS = ROOT / "store/assets/media"  # our own designs, in the app's design format


def frames(rows):
    return b"".join(bytes(v[i] << 4 | v[i + 1] for i in range(0, 490, 2)) for v in rows)


def design(file: Path):
    rows = []
    for f in json.loads(file.read_text())["frames"]:
        v = [round((12 + 215 * (b / 255) ** 0.6) / 227 * 15) if b else 0 for b in f["p"]] + [0]
        rows += [v] * max(1, round(f["d"] * FPS / 1000))
    (OUT / f"{file.stem.lower()}.bin").write_bytes(frames(rows))


def pack(src: str, name: str):
    raw = subprocess.run(["ffmpeg", "-loglevel", "error", "-i", SRC / f"{src}.gif", "-t", str(SECONDS),
                          "-vf", f"fps={FPS},scale={CELLS}:{CELLS}:flags=neighbor", "-pix_fmt", "gray", "-f", "rawvideo", "-"],
                         capture_output=True, check=True).stdout
    size, out, lit = CELLS * CELLS, bytearray(), 0
    for at in range(0, len(raw), size):
        frame = raw[at:at + size]
        v = [0 if frame[i] < 36 else max(1, round((frame[i] - 28) / 227 * 15)) for i in LEDS] + [0]
        out += frames([v])
        lit = len(out) if any(v) else lit
    out = out[:lit + 5 * 245]  # one-shot lights end dark: a short pause, not a long one
    (OUT / f"{name}.bin").write_bytes(out)
    return len(out)


OUT.mkdir(exist_ok=True)
assert len(LEDS) == 489
total = sum(pack(f"fx-{n}", n) for n in EFFECTS) + sum(pack(n, n) for n in SCENES)
for f in DESIGNS.glob("*.json"):
    design(f)
print(f"{len(EFFECTS) + len(SCENES)} lights, {total // 1024} KB")
