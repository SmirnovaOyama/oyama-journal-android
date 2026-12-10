# Oyama Journal for Android

A native Android app of [Oyama Journal](https://journal.mahiro.uk): Kotlin and
Jetpack Compose, no WebView. It works offline; the whole catalogue ships
inside it.

## What it takes from the site

Nothing is copied by hand, and none of the site's content is kept in this
repository. Before each build, `tools/sync.mjs` reads the sources of
[journal-mahiro-uk](https://github.com/SmirnovaOyama/journal-mahiro-uk) from a
checkout on this machine and writes `app/build/web/`:

| From the site | Becomes |
| --- | --- |
| `src/styles/oyama-tokens.css` | `gen/Tokens.kt`: colours, radii, durations, easings |
| `src/lib/mix.ts`, `traits.ts` | `gen/MixRules.kt`: what is made of a pair |
| `src/components/Doodle.tsx`, `icons/glyphs.ts` | `gen/Drawings.kt`: the hand-drawn icons |
| `src/lib/care.ts`, `src/components/CareNote.tsx` | `gen/Care.kt`: the kind note and the support lines |
| `src/lib/zh-*.ts` | `assets/words/*.json`: 正體 and 简体 |
| `public/data` | `assets/data`, and every structure drawn by `src/lib/molsvg.ts` into `assets/mol` |
| `public/app-icon-512-maskable.png` | the launcher icon |

A change to the site's tokens, words, rules, drawings or data reaches the app
on its next build.

## Design

Material 3 Expressive components, shapes and spring motion, themed with
Oyama's tokens. The accent stays terracotta, so there is no wallpaper colour.
Surfaces are flat and tonal: no shadows, gradients or blur. The doodles,
glyphs, structures, charts and the dose scale are the site's own drawings,
drawn on a Compose canvas.

Motion is springs throughout (`Motion` in `ui/Theme.kt`): pages slide, tabs
fade through, the intro's shape morphs as it's dragged, a chart's line draws
itself in. Nothing rises on enter.

## Build

Needs Node 22.18 or later (it runs the site's TypeScript as it is), JDK 17
and the Android SDK with platform 36.

The site is looked for beside this repository, with its packages installed:

```bash
git clone https://github.com/SmirnovaOyama/journal-mahiro-uk ../journal-mahiro-uk
```

```bash
npm install --prefix ../journal-mahiro-uk
```

```bash
./gradlew :app:installDebug
```

A checkout somewhere else is named with `-Psite=<dir>` or `OYAMA_SITE`.
`local.properties` with `sdk.dir=…` is written by Android Studio, or by hand.

## Builds on GitHub

`.github/workflows/build.yml` builds on every push to `main`, every pull
request, and when started by hand. It checks the port, builds a debug APK and
keeps it with the run: Actions, the run, Artifacts.

A debug APK is signed with a key made for that one run, so it does not install
over another build; the phone asks for the old one to be removed, and the
journal on it goes too. With a signing key in the repository's secrets (the
four `SIGNING_` names at the top of the workflow) a release APK is built as
well, minified and signed with that one key, and a tag such as `v0.2.0` puts
it on a GitHub release.

## Checking the port

The search, the mix checker, the course of a dose and the words are ported to
Kotlin. `tools/expected.mjs` runs the site's own code and writes down what it
answers; the unit tests hold the Kotlin to it.

```bash
node tools/expected.mjs build/expected.json
./gradlew :app:testDebugUnitTest -Pexpected=$PWD/build/expected.json
```

## What is in it

The intro, search, kinds, a substance's page (doses on the scale, course,
effects, combinations, sources), the mix checker, the journal (sessions with
their live chart, the dose form with its warnings, ratings and notes), saved,
settings (language, appearance, body weight, export and import) and the
emergency page.

## Moving from the website

There is no account in the app. A journal kept at journal.mahiro.uk comes
over as the file that site exports (Settings, Migrate from Oyama Journal
Web): doses, weighings, HRT records, medicines, limits and products.

## What is not, yet

- The site's account and its sync between devices.
- Sharing a session with someone watching, and watching someone else's.
- The HRT tracker's calibration to blood tests, its plan and its supplies.

The journal reads and writes the same export file as the site.

## Material 3 version

`material3` is pinned to `1.5.0-alpha18`: the stable 1.5.0 needs
`compileSdk 37`. With platform 37 installed, raise `compileSdk` and
`targetSdk` in `app/build.gradle.kts` and the version in
`gradle/libs.versions.toml`.
