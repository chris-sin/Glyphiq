// Glyphiq site: all content lives here once; the pages only hold slots.
const PLAY_URL = "https://play.google.com/store/apps/details?id=com.oxkrish.glyphiq";

const NAV = [["#effects", "Effects"], ["#features", "Features"], ["#festivals", "Festivals"], ["#toys", "Toys"], ["#faq", "Questions"]];

const EFFECTS = [
  ["tomoe", "Tomoe eye"], ["night-city", "Night city"], ["trend-t-rex", "T. rex"], ["disco-ball", "Disco ball"], ["trend-rocket", "Rocket"],
  ["cool-face", "Cool face"], ["spiral", "Dot galaxy"], ["turntable", "Turntable"], ["sunset-drive", "Sunset drive"], ["trend-duck", "Rubber duck"],
  ["kaleidoscope", "Rose window"], ["dragon-eye", "Dragon eye"], ["boombox", "Boombox"], ["trend-planet", "Ringed planet"], ["dance-pair", "Dancing pair"],
  ["wheel-turbine", "Turbine rim"], ["fireworks-2", "Fireworks 2"], ["plasma-ball", "Plasma ball"], ["trend-ufo", "Flying saucer"], ["lava-lamp", "Lava lamp"],
];

const FEATURES = [
  { title: "Your music, on the back", light: "spectrum", screen: "visualizer",
    body: "The matrix moves to whatever your phone plays, from any music or video app. Start it once and it carries on with the screen off." },
  { title: "Know who's calling", light: "call-orbit", screen: "call",
    body: "The caller's name lights up while it rings, for phone calls and calls in your chat apps. A light can stay on during the call too." },
  { title: "Only the messages that matter", light: "notify", screen: "notify",
    body: "Choose the apps, people and words that may light the back, and give each its own look. Set quiet hours, and a reminder for what you missed." },
  { title: "Timers and turns, at a glance", light: "progress-digital-minutes", screen: "progress",
    body: "A countdown, the next turn or a download, drawn as it goes. Put the phone face down and still know how long is left." },
  { title: "A ringtone from any song", light: "sunburst", screen: "lights",
    body: "Pick a song or a video, trim the part you like and choose its lights. Set it as your ringtone or notification sound on the spot." },
  { title: "No music needed", light: "text-big-scroll", screen: "live",
    body: "Your own words or any light, looping until you stop it. Set the tempo, shuffle through your favourites, or let a sleep timer end it." },
  { title: "Draw your own", light: "heart", screen: "editor",
    body: "Draw dot by dot and watch it appear on the back as you go. Or bring in a photo or a GIF and let Glyphiq turn it into light." },
];

const MOMENTS = [
  ["call-orbit", "Calls"], ["call-heartbeat", "Notifications"], ["charging", "Charging", 2], ["unlock-unlock-padlock", "Unlock", 18],
  ["lock-goodnight", "Lock"], ["alarm-bell-swing", "Alarms"], ["volume-ring", "Volume"], ["torch-campfire", "Torch"],
  ["shake-snow-globe", "Shake"], ["in_call-call-voice", "On a call"], ["progress-digital-minutes", "Timers and directions"], ["progress-download", "Downloads"],
];

const FESTIVALS = [
  ["new-year-cheers", "New Year"], ["christmas-tree", "Christmas"], ["diwali-diya", "Diwali"], ["lunar-new-year-lion", "Lunar New Year"], ["eid-lantern", "Eid"], ["holi-splash", "Holi"],
  ["hanukkah-menorah", "Hanukkah"], ["easter-bunny", "Easter"], ["mid-autumn-rabbit", "Mid-Autumn"], ["valentine-rose", "Valentine's"], ["halloween-pumpkin", "Halloween"], ["sankranti-kites", "Sankranti"],
  ["flag-india", "India"], ["flag-usa", "United States"], ["flag-uk", "United Kingdom"], ["flag-japan", "Japan"], ["flag-canada", "Canada"], ["flag-sweden", "Sweden"],
];

const TOYS = [
  ["face-bold", "Bold clock"], ["face-dial", "Dial clock"], ["face-flip", "Flip clock"], ["face-sweep", "Sweep clock"], ["face-slim", "Slim clock"],
  ["face-date", "Day and date"], ["face-battery", "Time and battery"], ["face-calendar", "Calendar"], ["face-alarm", "Time and alarm"], ["face-glance", "Glance"],
  ["battery", "Battery"], ["clock", "Clock"], ["focus", "Focus timer"], ["now-playing", "Now playing"], ["dash-demo", "Nod Dash"],
  ["dodge", "Tilt Dodge"], ["snake", "Tilt Snake"], ["zap", "Bug Zap"], ["dice", "Dice"], ["coin", "Coin flip"],
];

const SCREENS = [["home", "Home"], ["lights-list", "A switch for each kind of light"], ["tools", "Tools"], ["effects", "Light effects"], ["faces", "Clock faces"], ["designs", "Designs"],
  ["sounds", "Sounds"], ["trim", "Trimming a song"], ["games", "Games"], ["screen", "Screen lights"], ["home-light", "Home in the light theme"]];

const FAQ = [
  ["Which phones does it work on?", "Nothing Phone (3), with a Nothing OS version that lets apps use the Glyph Matrix. Phone (4a) Pro support is in beta: every light is redrawn for its smaller matrix, and some may not work yet. On other phones you see the previews on screen, and nothing lights on the back."],
  ["Does anything leave my phone?", "No. Glyphiq has no internet permission, so it can't send anything anywhere."],
  ["How do I add the Glyph Toys?", "Switch them on in Glyphiq, then add them in Nothing's Glyph Toys settings. On Phone (3), press the Glyph Button to move between them. Phone (4a) Pro has no Glyph Button, so it gets the always-on ones: the clocks and Battery."],
  ["My ringtone plays no lights on a call.", "Turn off Nothing's Generative ringtone in the phone's sound settings. While it's on, the phone plays its own ringtone and lights."],
  ["My notification sound's lights don't show.", "The phone plays them only while the screen is off, and only for about the first 3 seconds."],
  ["Why don't my lights show over a toy?", "Glyph Toys, ringtones and Nothing's own lights come first on the matrix. Glyphiq's show when none of those are playing."],
];

// Rendering
const $ = (sel) => document.querySelector(sel);
const fill = (sel, html) => document.querySelectorAll(sel).forEach((el) => { el.innerHTML = html; });
const light = (names, at) => `<canvas data-light="${names}"${at ? ` data-at="${at}"` : ""} aria-hidden="true"></canvas>`; // at: the frame it starts on
const screen = (name, alt) => `<img class="screen" src="img/screens/${name}.webp" alt="${alt}" width="630" height="1400" loading="lazy">`;
const home = $("#steps") ? "" : "./"; // other pages link back to the home page
const wordmark = `<a class="wordmark" href="${home || "#"}"><img src="img/icon.svg" alt="" width="36" height="36">Glyphiq</a>`;

fill("header", `<div class="wrap">${wordmark}<nav>${NAV.map(([href, text]) => `<a href="${href.startsWith("#") ? home + href : href}">${text}</a>`).join("")}</nav></div>`);
fill(".play", `<a class="button" href="${PLAY_URL}">Get it on Google Play</a>`);
fill("#effect-list", EFFECTS.map(([name, title], i) => `<button type="button" aria-pressed="${i === 0}" data-name="${name}">${light(name)}<span>${title}</span></button>`).join(""));
fill("#steps", FEATURES.map((f) => `<li><h2>${f.title}</h2><p>${f.body}</p></li>`).join(""));
const tile = ([name, title, at]) => `<figure>${light(name, at)}<figcaption>${title}</figcaption></figure>`;
fill("#moment-list", MOMENTS.map(tile).join(""));
fill("#festival-list", FESTIVALS.map(tile).join(""));
fill("#toy-list", TOYS.map(tile).join(""));
fill("#screens", SCREENS.map(([name, alt]) => screen(name, alt)).join(""));
fill("#faq-list", FAQ.map(([q, a]) => `<details><summary>${q}</summary><p>${a}</p></details>`).join(""));
fill("footer", `<div class="wrap">${wordmark}
  <p>Glyphiq is an independent app. It is not made by, endorsed by or affiliated with Nothing Technology Limited. Nothing, Phone (3), Phone (4a) Pro and Glyph are trademarks of their respective owners.</p>
  <p><a href="privacy.html">Privacy policy</a></p>
  <p>Type: Space Grotesk, Space Mono and Doto, under the <a href="fonts/OFL-spacegrotesk.txt">SIL Open Font License</a></p>
  <p>App and light designs © ${new Date().getFullYear()} Glyphiq. Free software under the <a href="https://github.com/chris-sin/Glyphiq/blob/main/LICENSE">GNU GPL</a>, version 3 or later.</p>
</div>`);

if (typeof Lights !== "undefined") Lights.start();

// The home page's phones
if ($("#steps")) {
  const calm = matchMedia("(prefers-reduced-motion: reduce)");

  // The phones follow the page and the pointer softly: each value closes a part of what is left, whatever the frame rate.
  const moving = new Map();
  let last = 0;
  const step = (t) => {
    const part = 1 - Math.exp(-Math.min(50, t - last) / 140);
    last = t;
    for (const [key, m] of moving) {
      m.at += (m.to - m.at) * part;
      if (Math.abs(m.to - m.at) < 0.001) m.at = m.to;
      m.el.style.setProperty(m.name, m.at.toFixed(4));
      if (m.at === m.to) { moving.delete(key); m.el[`glide${m.name}`] = m.at; }
    }
    if (moving.size) requestAnimationFrame(step);
  };
  function glide(el, name, to) {
    if (calm.matches) return;
    const key = `${el.className || el.id}${name}`, idle = !moving.size;
    if (moving.has(key)) moving.get(key).to = to;
    else moving.set(key, { el, name, to, at: el[`glide${name}`] ?? 0 });
    if (idle) { last = performance.now(); requestAnimationFrame(step); }
  }

  // Effects: the one you press plays on the phone.
  const closeup = $("#closeup .phone"), title = $("#closeup p");
  $("#effect-list").addEventListener("click", ({ target }) => {
    const button = target.closest("button");
    if (!button) return;
    document.querySelectorAll("#effect-list button").forEach((b) => b.setAttribute("aria-pressed", b === button));
    title.textContent = button.textContent;
    Phone.show(closeup, { light: button.dataset.name });
  });

  // Features: the phones beside the words show the step in the middle of the screen, and lean as you scroll.
  const steps = [...document.querySelectorAll("#steps li")], stage = $("#stage"), [back, front] = stage.querySelectorAll(".phone");
  let now = 0, waiting = false;
  const follow = () => {
    waiting = false;
    const middle = innerHeight * (matchMedia("(max-width: 860px)").matches ? 0.74 : 0.5);
    const boxes = steps.map((s) => s.getBoundingClientRect()), distance = (b) => Math.abs((b.top + b.bottom) / 2 - middle);
    const nearest = boxes.reduce((best, b, i) => (distance(b) < distance(boxes[best]) ? i : best), 0);
    if (nearest !== now) {
      steps[now].classList.remove("on"); steps[nearest].classList.add("on"); now = nearest;
      Phone.show(back, { light: FEATURES[now].light }); Phone.show(front, { screen: FEATURES[now].screen });
    }
    // Upright where a step is centred and where it hands over to the next one, so the lean never jumps.
    const off = Math.max(-1, Math.min(1, (boxes[now].top + boxes[now].bottom - 2 * middle) / boxes[now].height));
    glide(stage, "--lean", Math.sin(off * Math.PI));
  };
  steps[0].classList.add("on");
  addEventListener("scroll", () => { if (!waiting) { waiting = true; requestAnimationFrame(follow); } }, { passive: true });
  follow();

  // The first phone leans towards the pointer.
  const hero = $(".hero");
  if (matchMedia("(hover: hover)").matches) hero.addEventListener("pointermove", (e) => {
    glide(hero, "--mx", e.clientX / innerWidth - 0.5); glide(hero, "--my", e.clientY / innerHeight - 0.5);
  });
}
