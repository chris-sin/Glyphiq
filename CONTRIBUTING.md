# Contributing to Glyphiq

Thanks for helping. Bug reports, ideas and code are all welcome.

## Reporting a bug

Open an issue with:

- your phone, its Nothing OS version and the Glyphiq version (Settings → About)
- what you did, what you expected and what happened
- a photo or short video if it's about how a light looks

Leave out anything personal: names, notification text, phone numbers, or logs you haven't read through.

For a new feature or a bigger change, open an issue first so we can agree on the idea before you write it.

## Getting set up

Follow [Setup](README.md#setup) in the README, then check that everything builds:

```bash
./gradlew :glyph-core:test :app:lintDebug :app:assembleDebug
```

You don't need a phone for most work: `./gradlew :glyph-preview:run` plays every light on your computer, exactly as
the phone would.

## Making a change

1. Branch from `dev`, with one topic per branch. `dev` is where work happens; `main` holds what's released.
2. Keep the change small, and match the code around it.
3. Add or update tests for anything in `glyph-core`.
4. Run the checks above.
5. Open a pull request into `dev` that says what changed and why. Add before and after images if a light or screen looks different.

### Ground rules

- **`glyph-core` stays free of Android.** The phone, the previews and the tests all share it.
- **Lights are deterministic.** A frame depends only on time and the events received: no wall clock, no unseeded
  randomness. That is what makes the previews exact.
- **Both matrix sizes.** Each light has its own drawing for the Phone (3) (25×25) and the Phone (4a) Pro (13×13).
  Look at both.
- **No harsh flashing.** Lights pass the flash limits in the tests, at every setting.
- **Never rename saved ids or setting keys.** People's settings depend on them. Shown names can change.
- **Reuse before you add.** Look for a shared component or drawing helper first.
- **Privacy comes first.** No internet permission and no analytics. Never save or log notification text, names, file
  names or song titles.
- **Original work only.** Ideas from elsewhere are fine; copied code, artwork, fonts or characters are not.
- **Plain words in the app.** Short sentences, sentence case, no jargon.

### Snapshots

If you meant to change how a scene looks, accept the new snapshots and review the difference before committing:

```bash
./gradlew :glyph-core:test -Psnapshot.record
git diff glyph-core/src/test/snapshots
```

### Testing on a phone

`./scripts/e2e.py` checks every feature of the release build on a connected, unlocked Phone (3). It **erases Glyphiq's
data** on that phone. Run it before a release, or after changing services, permissions or anything that reaches the
matrix; add `--phone 4a-pro` to run it as a simulated Phone (4a) Pro. If you have no phone, say so in the pull request.

## Adding things

- **Scene:** add a `MatrixScene` in `glyph-core/.../scenes`, register it in `Scenes` and add a snapshot test.
- **Glyph Toy:** add its scene to `Scenes.toyIds` and an entry to `GlyphiqToys`, write
  `class FooToyService : SceneToyService("foo")`, add its `<service>` to `AndroidManifest.xml`, then run
  `./gradlew exportToyIcons`.
- **Matrix phone:** add a `DeviceProfile` in `DeviceProfiles` and its SDK target in `matrixSdkTarget()`. Check every
  light at its size with `GLYPH_EXPORT_PROFILE=<id> ./gradlew exportGlyphPreviews` (labelled `review-N.png` pages), or
  in the app with Developer options › Simulate a phone.
- **Light strip phone, such as the Phone (3a):** add a surface with each LED's position, a profile, and a
  `GlyphBackend` that uses the strip SDK. Previews draw any surface from its LED positions, so they need no change.

## Commits

- One topic per commit, with a short summary that names the area first: `Battery lights: settings on every look`.
- Use the body for what changed and why, when the summary isn't enough.
- Never commit the Glyph Matrix SDK, signing keys, build output or personal data. `.gitignore` covers the usual ones.

## Releases

For the maintainer. The signing key never leaves the maintainer's computer, and GitHub holds no secrets.

1. On `dev`, raise `versionCode` and `versionName`, and add a `## <version>` section to `CHANGELOG.md`: it becomes the
   release notes.
2. Merge into `main`, push, and wait for the checks to pass. They build and lint; they don't run the core or phone tests.
3. From that code, build the signed APK in Android Studio, then run the core tests and `./scripts/e2e.py --no-build`.
4. Run `./scripts/release.sh`. It checks the APK's signature, version and commit, asks, then puts it on GitHub Releases.

## Your contribution

Only send work you made yourself or have the right to share. By opening a pull request, you agree that it can be used
and published as part of Glyphiq, including in app stores, and shared under the project's [licence](LICENSE), including
the permission in [NOTICE](NOTICE).
