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
| `src/lib/mechanisms.ts` | `gen/Mechanisms.kt`: why a pair is dangerous, at length |
| `src/components/Doodle.tsx`, `icons/glyphs.ts` | `gen/Drawings.kt`: the hand-drawn icons |
| `src/lib/care.ts`, `src/components/CareNote.tsx` | `gen/Care.kt`: the kind note and the support lines |
| `src/lib/cnControlled.ts` | `gen/CnControlled.kt`: what is controlled in mainland China |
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

The search, the mix checker, the course of a dose, how often a substance is
used, the drug levels' ranges and the words are ported to Kotlin. `tools/expected.mjs` runs the site's own code and writes down what it
answers; the unit tests hold the Kotlin to it.

```bash
node tools/expected.mjs build/expected.json
./gradlew :app:testDebugUnitTest -Pexpected=$PWD/build/expected.json
```

## What is in it

The intro, search, kinds, a substance's page (doses on the scale, course,
effects, combinations, a medicine's label warnings, sources), the mix
checker, the journal, saved, settings (language, appearance, body weight,
export and import), Safer use with its nasal spray calculator, and the
emergency page.

The journal has the site's tabs: Overview (the session going on, sessions
over 30 days, 12 months or all, a card a substance with its tolerance and
how often it's used lately, and the weight), Log (every session as a list,
on a calendar or on a map), Tolerance, Weight, and Drug levels once it is
turned on in Settings, Features. A session's page has its chart, doses,
feelings, rating, combinations, name and place; a place can be pinned to
where the phone is, to about a hundred metres. The app asks for no
network access, so the map draws the pins on a ruled ground without the
site's OpenStreetMap tiles.

In Chinese, the doses of substances controlled in mainland China are shown
only after the disclaimer on a substance's page is ticked, as on the site.

## Outside the app

Two widgets for the home screen (`outside/Widgets.kt`, drawn with Glance).
Session isn't the journal's card made small. With a session going on it is
the time left, counting down, over a line for each substance (its name, where
it is, when it ends) and the night's curves laid one over another as the
session's chart has them, inked as far as now and pencilled from there on.
With nothing going on it is how long ago the last session
was, over the last four weeks a dot a day. Down its side are Log a dose and
the emergency page. Shortcuts
is the ways in: log, mix, safer use, emergency. The curves and the icons are
the app's own drawings, made into pictures; the widget picker shows the
intro's example night, never the journal. From Android 15 the app makes the
picker's pictures itself, in its own language and colours, and makes them
again after each update, since the system forgets them then. Until it has,
and before Android 15, the picker shows the pictures built into the app
(`res/drawable-nodpi`, `res/drawable-night-nodpi`), in the phone's language.

The session going on can also stay in a notification (`outside/LiveUpdate.kt`;
Settings, Features, Session in a notification, off until turned on, and the
only thing the app asks leave to notify for). On Android 16 it is a Live
Update, the nearest thing to the Dynamic Island: a chip in the status bar
counting down to the end, and in the shade where each substance is, in
words, over a bar of how far through the night it is. A Live Update's bar
can only be one bar, so each substance's own curve is in the notification's
picture, beside the words. Before Android 16 it is an ordinary notification
that stays.

What is shown is worked out once, while the journal is open, for the rest of
the night, and moved on by alarms that carry it: nothing reads the journal
in the background that couldn't be read anyway, and nothing of it is written
anywhere new. With the lock on, the notification doesn't name what was taken
and the Session widget shows nothing from the journal. On a locked phone that
hides notification contents, only that a session is going on and when it ends.

## Moving from the website

There is no account in the app. A journal kept at journal.mahiro.uk comes
over as the file that site exports (Settings, Migrate from Oyama Journal
Web): doses, weighings, blood levels, medicines, limits and products. Files
from PsychonautWiki Journal and PsyLog are read too.

## What is not, yet

- The site's account and its sync between devices.
- Sharing a session with someone watching, and watching someone else's.
- The session going on shown full screen for others, and the site's
  two-pane layouts for wide screens.

The journal reads and writes the same export file as the site. The site took
its HRT tab out; what a file holds of it is carried along untouched.

## Material 3 version

`material3` is pinned to `1.5.0-alpha18`: the stable 1.5.0 needs
`compileSdk 37`. With platform 37 installed, raise `compileSdk` and
`targetSdk` in `app/build.gradle.kts` and the version in
`gradle/libs.versions.toml`.
