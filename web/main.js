// Glyphiq site: all content lives here once; index.html and privacy.html only hold slots.
const PLAY_URL = null; // set to the Play listing URL once the app is published

const FEATURES = [
  { label: "Music visualizer", title: "Your music, on the back",
    body: "The matrix moves to whatever your phone plays, from any music or video app. It keeps going with the screen off and rests when nothing plays.",
    points: ["More than 40 light effects in five sets: Music, Motion, Eyes, Text and Classic", "Tune each one: shape, look and how it follows the beat"],
    screen: "effects", matrix: ["visualizer"] },
  { label: "Live animation", title: "Your words, looping",
    body: "Your name, your words or a light loop, playing on the back until you stop it. No music needed.",
    points: ["Set the tempo and shuffle through looks", "A sleep timer stops it for you"],
    screen: "live", matrix: ["marquee"] },
  { label: "Lights for moments", title: "Know who's calling",
    body: "Short lights on the back when something happens, so you know without turning the phone over.",
    points: ["Call lights show the caller's name while it rings", "Notification lights for the apps, people and words you choose, each with its own look", "Battery lights for plugging in, low battery and charged"],
    matrix: ["call", "notify", "charging"] },
  { label: "Sounds", title: "A ringtone from any song",
    body: "Pick a song or a video, trim the part you like and choose a light effect, or frame the video's own picture. The lights play on the matrix when your phone rings.",
    points: ["Ringtones and notification sounds, set straight from the app", "Opens existing Glyph ringtones too"],
    screen: "sounds" },
];

const TOYS = [
  ["battery", "Battery", "A ring, segments, liquid or big digits"],
  ["clock", "Clock", "Digits, analog, orbit or sky"],
  ["focus", "Focus timer", "Work and break, nod to start"],
  ["now-playing", "Now playing", "What's playing, and how far in"],
  ["dash", "Nod Dash", "An endless runner: nod to jump"],
  ["dodge", "Tilt Dodge", "Tilt to dodge falling blocks"],
  ["snake", "Tilt Snake", "Steer by tipping the phone"],
  ["zap", "Bug Zap", "Hold the crosshair on the target"],
  ["dice", "Dice", "One or two, nod to roll"],
  ["coin", "Coin flip", "Heads or tails, with streaks"],
];

const FAQ = [
  ["Which phones does it work on?", "Nothing Phone (3) only, with a Nothing OS version that lets apps use the Glyph Matrix. On other phones you see the on-screen preview only."],
  ["Does anything leave my phone?", "No. Glyphiq has no internet permission, so it can't send anything anywhere. Notification text is checked on the phone and never stored, and sound is only read to drive the lights."],
  ["How do I add the Glyph Toys?", "Switch the toys on in Glyphiq, then pick them in Nothing's Glyph Toys settings. Press the Glyph Button on the back to move between them."],
  ["My ringtone plays no lights on a call.", "Check that Nothing's Generative ringtone is off in the phone's sound settings. When it's on, the phone uses its own ringtone and lights."],
  ["My notification sound's lights don't show.", "The phone plays a notification sound's lights only while the screen is off, and only for about the first 3 seconds. That's why notification sounds are at most 10 seconds long in Glyphiq."],
  ["My ringtone plays a plain light instead of mine.", "The phone can read only a limited amount of light data from a sound file. Glyphiq keeps every saved sound inside that limit, and tells you if a part is too busy to fit."],
  ["Why don't my lights show over a toy?", "Glyph Toys, ringtones and Nothing's own lights come first on the matrix. App lights show when none of those are playing."],
];

const NAV = [["#features", "Features"], ["#toys", "Toys"], ["#faq", "FAQ"], ["privacy.html", "Privacy", "keep"]];

// Rendering
const $ = (sel) => document.querySelector(sel);
const fill = (sel, html) => { const el = $(sel); if (el) el.innerHTML = html; };
const matrix = (name, extra = "") => `<div class="matrix ${extra}"><img src="img/matrix/${name}.webp" alt="" loading="lazy"></div>`;
const list = (items) => items.length ? `<ul>${items.map((i) => `<li>${i}</li>`).join("")}</ul>` : "";
const home = $("#feature-list") ? "" : "./"; // other pages link back to the home page

fill("header", `<div class="wrap">
  <a class="wordmark" href="${home || "#"}"><img src="img/icon.svg" alt="">Glyphiq</a>
  <nav>${NAV.map(([href, text, cls = ""]) => `<a class="${cls}" href="${href.startsWith("#") ? home + href : href}">${text}</a>`).join("")}</nav>
</div>`);

fill("#play", PLAY_URL
  ? `<a class="button" href="${PLAY_URL}">Get it on Google Play</a>`
  : `<span class="button" aria-disabled="true">Coming to Google Play</span>`);

fill("#feature-list", FEATURES.map((f) => `<article class="panel feature split">
  <div><p class="label">${f.label}</p><h2>${f.title}</h2><p>${f.body}</p>${list(f.points)}</div>
  <div class="media">${f.screen ? `<img class="screen" src="img/screens/${f.screen}.webp" alt="${f.label} screen in Glyphiq" loading="lazy">` : ""}${(f.matrix || []).map((m) => matrix(m)).join("")}</div>
</article>`).join(""));

fill("#toy-list", TOYS.map(([id, name, line]) => `<div class="panel toy">${matrix(id)}<h3>${name}</h3><p>${line}</p></div>`).join(""));

fill("#faq-list", FAQ.map(([q, a]) => `<details><summary>${q}</summary><p>${a}</p></details>`).join(""));

fill("footer", `<div class="wrap">
  <a class="wordmark" href="${home || "#"}"><img src="img/icon.svg" alt="">Glyphiq</a>
  <p>Glyphiq is an independent app. It is not made by, endorsed by or affiliated with Nothing Technology Limited. Nothing, Phone (3) and Glyph are trademarks of their respective owners.</p>
  <p><a href="privacy.html">Privacy policy</a> · Type: Space Grotesk, Space Mono and Doto, under the <a href="fonts/OFL-spacegrotesk.txt">SIL Open Font License</a>.</p>
  <p>© ${new Date().getFullYear()} Glyphiq</p>
</div>`);
