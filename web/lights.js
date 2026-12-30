// Light designs © Glyphiq. If you use them, please credit Glyphiq.
// <canvas data-light="spiral"> plays while it is on screen; several names ("spiral warp") take turns.
const Lights = (() => {
  const FPS = 15, BYTES = 245, TURN = 90, SIZE = 25; // TURN: frames before the next name
  const LEDS = [];
  for (let y = 0; y < SIZE; y++) for (let x = 0; x < SIZE; x++) if (Math.hypot(x - 12, y - 12) <= 12.5) LEDS.push([x, y]);
  const GREYS = Array.from({ length: 16 }, (_, i) => { const g = i ? Math.round(28 + (227 * i) / 15) : 28; return `rgb(${g},${g},${g})`; });

  const files = new Map();
  const load = (name) => {
    if (!files.has(name)) files.set(name, fetch(`${Lights.path}${name}.bin`).then((r) => r.arrayBuffer()).then((b) => new Uint8Array(b))
      .catch(() => { files.delete(name); return null; })); // tried again the next time it's on screen
    return files.get(name);
  };
  const level = (data, frame, i) => { const b = data[frame * BYTES + (i >> 1)]; return i & 1 ? b & 15 : b >> 4; };

  /** Draws one frame: a round black face (unless `bare`) with every LED on it. */
  function draw(canvas, data, frame) {
    const g = canvas.getContext("2d"), w = canvas.width, bare = canvas.dataset.bare !== undefined;
    const cell = w / (bare ? 25 : 27.4), edge = (w - cell * 25) / 2, side = cell * 0.8, gap = (cell - side) / 2;
    const paths = GREYS.map(() => null);
    LEDS.forEach(([x, y], i) => {
      const p = (paths[level(data, frame, i)] ??= new Path2D());
      const a = edge + x * cell + gap, b = edge + y * cell + gap;
      if (cell > 7) p.roundRect(a, b, side, side, cell * 0.16); else p.rect(a, b, side, side);
    });
    g.clearRect(0, 0, w, w);
    if (!bare) { g.fillStyle = "#000"; g.beginPath(); g.arc(w / 2, w / 2, w / 2, 0, 7); g.fill(); }
    paths.forEach((p, i) => { if (p) { g.fillStyle = GREYS[i]; g.fill(p); } });
    if (canvas.dataset.glow !== undefined) glow(g, w);
  }

  /** The light's own bloom: the picture again, blurred by drawing it small and back up. */
  const small = document.createElement("canvas");
  function glow(g, w) {
    small.width = small.height = 44;
    const s = small.getContext("2d");
    s.drawImage(g.canvas, 0, 0, 44, 44);
    g.save();
    g.beginPath(); g.arc(w / 2, w / 2, w / 2, 0, 7); g.clip();
    g.globalCompositeOperation = "lighter"; g.globalAlpha = 0.32; g.imageSmoothingQuality = "high";
    g.drawImage(small, 0, 0, w, w);
    g.restore();
  }

  const still = matchMedia("(prefers-reduced-motion: reduce)");
  const playing = new Set();
  let tick = -1;

  function show(canvas) {
    const s = canvas._light;
    const data = s.data[Math.floor(s.at / TURN) % s.names.length];
    if (!data) return; // the next one is still loading
    const frames = data.length / BYTES;
    draw(canvas, data, (s.names.length > 1 ? s.at % TURN : s.at) % frames);
  }

  function loop(now) {
    const t = Math.floor((now / 1000) * FPS);
    if (t !== tick && !still.matches) {
      tick = t;
      for (const c of playing) { c._light.at++; show(c); }
    }
    if (playing.size) requestAnimationFrame(loop);
  }

  const seen = new IntersectionObserver((entries) => entries.forEach(({ target: c, isIntersecting }) => {
    if (!isIntersecting) return playing.delete(c);
    const s = c._light, w = Math.round(c.clientWidth * Math.min(devicePixelRatio, 2));
    if (w && c.width !== w) c.width = c.height = w;
    s.names.forEach((n, i) => load(n).then((d) => { if (!d || s.names[i] !== n) return; s.data[i] = d; if (i === 0) show(c); }));
    const idle = !playing.size;
    playing.add(c);
    if (idle) requestAnimationFrame(loop);
  }), { rootMargin: "80px" });

  /** Starts every light canvas inside [root]. */
  function start(root = document) {
    root.querySelectorAll("canvas[data-light]").forEach((c, k) => {
      if (c._light) return;
      c._light = { names: c.dataset.light.split(" "), data: [], at: +(c.dataset.at ?? 20 + k * 7) };
      seen.observe(c);
    });
  }

  /** Plays another light on a canvas, once it has loaded. */
  function swap(canvas, name) {
    canvas.dataset.light = name;
    if (!canvas._light) return;
    load(name).then((d) => {
      if (!d || canvas.dataset.light !== name) return;
      Object.assign(canvas._light, { names: [name], data: [d], at: +(canvas.dataset.at ?? 20) });
      if (canvas.width) show(canvas);
    });
  }

  return { path: "lights/", start, swap, load, draw, BYTES };
})();
