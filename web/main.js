// Glyphiq site: all content lives here once; the pages only hold slots.
const PLAY_URL = "https://play.google.com/store/apps/details?id=com.oxkrish.glyphiq";

const NAV = [["#effects", "Effects"], ["#moments", "Moments"], ["#toys", "Toys"], ["#faq", "Questions"], ["privacy.html", "Privacy"]];

const WALL = [
  "kaleidoscope night-city mirror-bars tomoe turntable fireworks-2 synthwave radar pixel-pet spiral-eye oscilloscope lava-lamp",
  "sunset-drive iris-eye warp disco-ball halo mixtape sunburst neon-sign pinwheel-eye boombox rain emoji-face",
].map((row) => row.split(" "));

const FEATURES = [
  { title: "Your music, on the back", light: "spectrum", screen: "visualizer",
    body: "The matrix moves to whatever your phone plays, from any music or video app. Start it once and it carries on with the screen off.",
    points: ["Finds the beat, so the lights land on it", "Set the shape, the look and how closely it follows"] },
  { title: "Know who's calling", light: "call-orbit", screen: "call",
    body: "The caller's name lights up while it rings. Choose the apps, people and words that may light the back, and give each its own look.",
    points: ["Works with other calling apps too", "Quiet hours, and gentle reminders"] },
  { title: "A ringtone from any song", light: "kaleidoscope", screen: "lights",
    body: "Pick a song or a video, trim the part you like and choose its lights. Set it as your ringtone or notification sound on the spot.",
    points: ["A video's own picture can become the lights", "Made on your phone, in seconds"] },
  { title: "Draw your own", light: "heart", screen: "editor",
    body: "Draw dot by dot and watch it appear on the back as you go. Or bring in a photo or a GIF and let Glyphiq turn it into light.",
    points: ["Animate frame by frame", "Save, share and open designs"] },
];

const MOMENTS = [
  ["call-orbit", "Calls"], ["call-heartbeat", "Notifications"], ["charging", "Charging"], ["unlock-unlock-padlock", "Unlock"],
  ["lock-goodnight", "Lock"], ["alarm-bell-swing", "Alarms"], ["volume-ring", "Volume"], ["torch-torch-bulb", "Torch"],
  ["shake-snow-globe", "Shake"], ["in_call-call-voice", "On a call"],
];

const TOYS = [
  ["face-bold", "Bold clock"], ["face-dial", "Dial clock"], ["face-flip", "Flip clock"], ["face-sweep", "Sweep clock"], ["face-slim", "Slim clock"],
  ["face-date", "Day and date"], ["face-battery", "Time and battery"], ["face-calendar", "Calendar"], ["face-alarm", "Time and alarm"], ["face-glance", "Glance"],
  ["battery", "Battery"], ["clock", "Clock"], ["focus", "Focus timer"], ["now-playing", "Now playing"], ["dash-demo", "Nod Dash"],
  ["dodge", "Tilt Dodge"], ["snake", "Tilt Snake"], ["zap", "Bug Zap"], ["dice", "Dice"], ["coin", "Coin flip"],
];

const SCREENS = [["home", "Home"], ["visualizer", "Music visualizer"], ["effects", "Light effects"], ["faces", "Clock faces"], ["designs", "Designs"],
  ["editor", "Design editor"], ["trim", "Trimming a song"], ["games", "Games"], ["screen", "Screen lights"], ["home-light", "Home in the light theme"]];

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
const light = (names) => `<canvas data-light="${names}" aria-hidden="true"></canvas>`;
const screen = (name, alt) => `<img class="screen" src="img/screens/${name}.webp" alt="${alt}" width="630" height="1400" loading="lazy">`;
const home = $("#feature-list") ? "" : "./"; // other pages link back to the home page
const wordmark = `<a class="wordmark" href="${home || "#"}"><img src="img/icon.svg" alt="" width="36" height="36">Glyphiq</a>`;

fill("header", `<div class="wrap">${wordmark}<nav>${NAV.map(([href, text]) => `<a href="${href.startsWith("#") ? home + href : href}">${text}</a>`).join("")}</nav></div>`);
fill(".play", `<a class="button" href="${PLAY_URL}">Get it on Google Play</a>`);
// Each row twice, so it can drift round without a seam.
fill("#wall", WALL.map((row) => `<div class="row">${[...row, ...row].map(light).join("")}</div>`).join(""));
fill("#feature-list", FEATURES.map((f) => `<article class="feature">
  <div class="copy"><h2>${f.title}</h2><p>${f.body}</p><ul>${f.points.map((p) => `<li>${p}</li>`).join("")}</ul></div>
  <div class="media">${light(f.light)}${screen(f.screen, `${f.title}: the screen in Glyphiq`)}</div>
</article>`).join(""));
const tile = ([name, title]) => `<figure>${light(name)}<figcaption>${title}</figcaption></figure>`;
fill("#moment-list", MOMENTS.map(tile).join(""));
fill("#toy-list", TOYS.map(tile).join(""));
fill("#screens", SCREENS.map(([name, alt]) => screen(name, alt)).join(""));
fill("#faq-list", FAQ.map(([q, a]) => `<details><summary>${q}</summary><p>${a}</p></details>`).join(""));
fill("footer", `<div class="wrap">${wordmark}
  <p>Glyphiq is an independent app. It is not made by, endorsed by or affiliated with Nothing Technology Limited. Nothing, Phone (3), Phone (4a) Pro and Glyph are trademarks of their respective owners.</p>
  <p><a href="privacy.html">Privacy policy</a> · Type: Space Grotesk, Space Mono and Doto, under the <a href="fonts/OFL-spacegrotesk.txt">SIL Open Font License</a></p>
  <p>App and light designs © ${new Date().getFullYear()} Glyphiq. The light designs are free for noncommercial use with credit and a link to this site.</p>
</div>`);

if (typeof Lights !== "undefined") Lights.start();
