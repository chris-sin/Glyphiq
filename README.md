# Glyphiq

Android app and Glyph Toys for the Nothing Phone (3) Glyph Matrix, built so you can see exactly what
the matrix will show before it reaches the phone, and add other Nothing phones later.

## Layout

| Module | What it is |
|---|---|
| `glyph-core/` | Pure Kotlin, no Android. Device profiles, LED geometry, frames, drawing canvas, scenes. All rendering lives here. |
| `glyph-preview/` | Desktop previewer, PNG/GIF export, Glyph Toy icon generator. Renders the same `glyph-core` scenes. |
| `app/` | Android app: Nothing SDK backend, in-app live preview, mirror-to-phone, Glyph Toy services. |

A scene's frames depend only on time and button events, so the phone, Android Studio previews, the
desktop previewer and the snapshot tests all produce the same frames.

## Setup

```bash
./scripts/fetch-glyph-sdk.sh        # Nothing's SDK .aar into app/libs (not redistributable, git-ignored)
```
Open the folder in Android Studio. The JDK is Android Studio's bundled one.

If a command-line build fails with `jlink executable ... does not exist`, Gradle has picked up an incomplete JDK
(for example one bundled with a VS Code extension). Point it at Android Studio's JDK:
```bash
./gradlew -Dorg.gradle.java.installations.auto-detect=false \
  -Dorg.gradle.java.installations.paths="/Applications/Android Studio.app/Contents/jbr/Contents/Home" <tasks>
```

## Ways to preview

| Where | How |
|---|---|
| Desktop, live | `./gradlew :glyph-preview:run`. Space = press, L = long press, A = AOD tick, R = restart |
| GIF / PNG | `./gradlew exportGlyphPreviews` writes `build/glyph-previews/<device>/<scene>.{gif,png}` |
| Android Studio | `@Preview`s in `app/.../ui/GlyphSurfacePreview.kt` |
| App on any phone / emulator | Live preview; tap = Glyph Button press, long press = change |
| Phone (3) | Turn on **Mirror to the Glyph Matrix** in the app, or use the toys (below) |
| Tests | `./gradlew :glyph-core:test`. Snapshots in `glyph-core/src/test/snapshots`; accept intended changes with `-Psnapshot.record` |

## On a Phone (3)

```bash
scripts/device.sh check     # confirm the phone and Nothing OS version
scripts/device.sh install   # build, install, launch
scripts/device.sh toys      # add "Pulse" / "Press counter" to the Glyph Button carousel
scripts/device.sh logs      # GlyphMatrix / GlyphToy logs
scripts/device.sh screen    # mirror the main screen (brew install scrcpy)
```
In-app mirroring needs Nothing OS system version 20250801 or later; the Toys manager shortcut needs 20250829 or later.

## Adding things

- **New scene:** add a `MatrixScene` in `glyph-core/.../scenes`, register it in `Scenes`, then run `./gradlew exportToyIcons`.
- **New toy:** `class FooToyService : SceneToyService("foo")` plus a `<service>` entry in `AndroidManifest.xml`.
- **New matrix phone (e.g. Phone (4a) Pro, 13×13):** add a `DeviceProfile` in `DeviceProfiles` and its SDK target in `matrixSdkTarget()`.
- **Light strip phone (Phone (3a)):** add a `ZoneSurface` (each LED's position), a profile, and a `GlyphBackend`
  that uses the strip SDK's `GlyphManager`. Previews draw any surface from its LED positions, so they need no change.
  Scenes declare which surfaces they support through `supports()`.

## FAQ

**My ringtone or notification sound plays a plain light instead of mine. Why?**
The phone can only read a limited amount of light data from a sound file. If there is more, it quietly
plays its standard light instead. Glyphiq keeps every saved sound inside that limit: long or very busy
lights are simplified a little (slightly fewer brightness steps, slightly fewer changes a second) so
they still play. If they still don't fit, Glyphiq doesn't save the file and says so. Choose a shorter
part of the sound or a calmer effect and save again. This limit isn't documented by Nothing; it was
measured on a Phone (3) in December 2026 (see `CompositionCodec.AUTHOR_BUDGET`).
For the technically curious: Nothing OS reads the light data through an Android system call
(binder), and Android caps such a call at about 1 MB, shared with everything else in flight. The
data travels as UTF-16 text, so it takes up twice its size in the file. Glyphiq keeps it under
384 KB, which leaves a safety margin.

**My ringtone plays no lights at all on a call.**
Check that Nothing's *Generative ringtone* is off in the phone's ringtone settings. When it's on,
the phone uses its own generated ringtone and lights, whatever ringtone you picked.

**My notification sound's lights don't show.**
The phone plays a notification sound's lights only while the screen is off, and only for about the
first 3 seconds. That's why notification sounds are at most 10 seconds long in Glyphiq.

**The lights start late when I preview the sound in the phone's Settings.**
The Settings preview reads all the light data before it starts, so long sounds start late there.
Real calls and notifications start the lights with the sound. Shorter sounds preview sooner.

## References

- [GlyphMatrix-Developer-Kit](https://github.com/Nothing-Developer-Programme/GlyphMatrix-Developer-Kit): official SDK and docs

## Licence note

Nothing's Glyph SDK licence forbids redistributing the SDK and **prohibits commercial use without
Nothing's prior written permission**. Get that permission before shipping this commercially or for a client.
