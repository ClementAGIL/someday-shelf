# Someday Shelf

A personal Android app that replaces an unused Kindle. It keeps your ebooks and audiobooks in one
local library, remembers exactly where you stopped, and gives you a small daily push to pick one up again.

The library is split into three shelves:

- **Someday**: the unread pile.
- **Reading now**: books and audiobooks in progress.
- **Finished**: completed books, shown as spines on a bookshelf (Shelf tab) that fills up over time.

> Status: **v1 feature-complete** (debug builds). Every item of the plan in
> [CLAUDE.md](CLAUDE.md#4-plan-one-commit-per-item-ticked-when-committed) is done and was checked on a real phone.
> Since v1: several improvement rounds, a brand pass (cobalt icon, colours and an animated splash) and a global code review.
> Not built yet: release signing, an evolving character, and a shop (both optional stretch goals in the spec).

## Features

| Area | What it does |
| --- | --- |
| Library | Imports a folder you pick (Storage Access Framework), extracts titles, authors and covers, and lets you search, sort, filter and switch between grid and list; a "Continue" card resumes the latest book, and books in progress show the time left |
| Ebooks | EPUB (via Readium), PDF, CBZ comics, plain TXT, with an exact resume position, a table of contents (EPUB) and a draggable progress bar, adjustable font, spacing, margins, page theme and brightness, optional page turns with the volume keys (with on-screen volume buttons while an audiobook plays); the screen stays on while you read |
| Audiobooks | MP3, M4A/M4B (with chapters), OGG/OPUS, FLAC/WAV, including multi-file audiobooks; background playback, lockscreen controls, 0.75–3× speed, sleep timer, optional smart rewind after a pause; a finished audiobook leaves the mini-player |
| Reminders | A daily notification at your chosen time and days. Its wording changes from day to day, and it stays quiet if you've already read that day |
| Stats | Pages read, minutes listened and total time for the week, month, year and all-time, with bar charts and an optional weekly goal |
| Recaps | Swipeable weekly/monthly/yearly summaries with a "reading personality" tag and a fun (clearly not scientific) comparison |
| Gamification | Time-based XP, levels, a daily streak with a multiplier and freeze days, 10 badges, and the finished-books bookshelf (all recomputed from your reading history); spines are sized by length, with a ▶ mark on audiobooks, and tapping one shows that book's story (dates, time spent, sessions, pace); a finished book closes and slides onto the shelf, a new badge gets its own animated moment, and anything finished while the app was closed is announced on the next launch |
| Settings | English / French (independent of the phone's language), Light / Dark / System theme, weekly goal, smart rewind |
| Look | Cobalt / sunflower / cream colours from the app icon (light and dark), themed icon on Android 13+, an animated splash on launch (tap to skip) |

Not supported on purpose: MOBI/AZW3 (convert them to EPUB with Calibre first), CBR, cloud sync, any store.

## Tech stack

Kotlin · Jetpack Compose (Material 3) · MVVM + Repository · Hilt · Room · DataStore ·
Readium Kotlin Toolkit · PdfRenderer · Media3 ExoPlayer + MediaSessionService · WorkManager · Coil.
Min SDK 26 (Android 8.0). The reasoning behind each choice is in [CLAUDE.md §3](CLAUDE.md#3-technical-decisions).

## Building

Requirements: JDK 17 and the Android SDK (compile SDK 37.2, which the Android Gradle Plugin downloads on first build).

```bash
./gradlew assembleDebug          # build the debug APK
./gradlew installDebug           # install on a connected device / emulator
./gradlew lintDebug              # static checks
```

The APK is written to `app/build/outputs/apk/debug/`. The debug build installs as `com.clementagil.somedayshelf.debug`.

## Getting started on the phone

1. Put your books and audiobooks in a folder. Each sub-folder of audio files becomes one audiobook, and each `.m4b` file is its own audiobook.
2. Open the app, tap **Add folder** and pick that folder. Scanning runs in the background, and it runs again each time you open the app.
3. Tap a book to read it, or an audiobook to listen. Long-press any item to move it between shelves.
4. Turn on the daily reminder in **Settings**. Your weekly recap appears automatically once a week is over.

## Documentation

- [docs/SPEC.md](docs/SPEC.md): the original product and technical specification.
- [CLAUDE.md](CLAUDE.md): development rules, technical decisions (including deviations from the spec) and the build plan.
- [docs/brand/](docs/brand/): the icon (SVG), the splash animation spec and its HTML prototype.
