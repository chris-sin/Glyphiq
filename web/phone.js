// The phone, turned in CSS: 0deg shows its back, 180deg its screen. Its size is --w, the width of the 340x700 drawing.
// <div class="phone" data-light="tomoe" data-screens="home call"> is filled in here; Phone.show() changes what it shows.
const Phone = (() => {
  const DEPTH = 36, SLABS = 13;
  const z = (units) => `transform:translateZ(calc(var(--w) * ${units / 340}))`;
  const picture = (name) => `<img src="img/screens/${name}.webp" alt="" data-screen="${name}" width="630" height="1400">`;

  function build(el) {
    const screens = el.dataset.screens?.split(" ") ?? [];
    const side = Array.from({ length: SLABS }, (_, i) => {
      const at = i / (SLABS - 1), rim = Math.exp(-(((Math.min(at, 1 - at) - 0.1) / 0.06) ** 2)), v = Math.round(40 + 74 * rim + 18 * at);
      return `<i style="background:rgb(${v} ${v} ${v + 3});${z((at - 0.5) * (DEPTH - 1))}${at === 0 || at === 1 ? " scale(.985,.993)" : ""}"></i>`;
    }).join("");
    const lenses = [3, 6, 9, 11].map((up) => `<img class="lenses" src="img/phone/lenses.webp" alt="" style="${z(DEPTH / 2 + up)}">`).join("");
    el.innerHTML = `${side}<div class="back" style="${z(DEPTH / 2)}"><img src="img/phone/back.webp" alt="" width="1428" height="2940">
      <canvas data-light="${el.dataset.light}" data-glow data-at="${el.dataset.at ?? 20}"></canvas></div>${lenses}
      ${screens.length ? `<div class="front" style="transform:rotateY(180deg) translateZ(calc(var(--w) * ${DEPTH / 680}))"><div class="glass">${screens.map(picture).join("")}</div></div>` : ""}`;
    show(el, { screen: screens[0] });
  }

  function show(el, { light, screen }) {
    if (light) Lights.swap(el.querySelector("canvas"), light);
    if (screen) el.querySelectorAll("[data-screen]").forEach((img) => img.classList.toggle("on", img.dataset.screen === screen));
  }

  document.querySelectorAll(".phone").forEach(build);
  return { show };
})();
