# Someday Shelf

A personal Android app that replaces an unused Kindle. It keeps your ebooks and audiobooks in one
local library, remembers exactly where you stopped, and gives you a small daily push to pick one up again.

The library is split into three shelves:

- **Someday**: the unread pile.
- **Reading now**: books and audiobooks in progress.
- **Finished**: completed books, shown as spines on a bookshelf that fills up over time.

> Status: **in development**. See the plan in [CLAUDE.md](CLAUDE.md#4-plan-one-commit-per-item-ticked-when-committed).

## Features (v1 target)

| Area | What it does |
| --- | --- |
| Library | Imports a folder you pick (Storage Access Framework), extracts titles, authors and covers, and lets you sort, filter and switch between grid and list |
| Ebooks | EPUB (via Readium), PDF, CBZ comics, plain TXT, with an exact resume position and adjustable font, spacing, margins and page theme |
| Audiobooks | MP3, M4A/M4B (with chapters), OGG/OPUS, FLAC/WAV, including multi-file audiobooks; background playback, lockscreen controls, 0.75–3× speed, sleep timer |
| Reminders | A daily notification at your chosen time and days. Its wording changes from day to day, and it stays quiet if you've already read that day |
| Stats | Pages read, minutes listened and total time for the week, month, year and all-time, with bar charts |
| Recaps | Swipeable weekly/monthly/yearly summaries with a "reading personality" tag and a fun (clearly not scientific) comparison |
| Gamification | Time-based XP, levels, a daily streak with a multiplier and freeze days, badges, and the finished-books bookshelf |
| Settings | English / French (independent of the phone's language), Light / Dark / System theme |

Not supported on purpose: MOBI/AZW3 (convert them to EPUB with Calibre first), CBR, cloud sync, any store.

## Tech stack

Kotlin · Jetpack Compose (Material 3) · MVVM + Repository · Hilt · Room · DataStore ·
Readium Kotlin Toolkit · PdfRenderer · Media3 ExoPlayer + MediaSessionService · WorkManager · Coil.
Min SDK 26 (Android 8.0). The reasoning behind each choice is in [CLAUDE.md §3](CLAUDE.md#3-technical-decisions).

## Building

Requirements: JDK 17 and the Android SDK (platform 36).

```bash
./gradlew assembleDebug          # build the debug APK
./gradlew installDebug           # install on a connected device / emulator
./gradlew lintDebug              # static checks
```

The APK is written to `app/build/outputs/apk/debug/`.

## Documentation

- [docs/SPEC.md](docs/SPEC.md): the original product and technical specification.
- [CLAUDE.md](CLAUDE.md): development rules, technical decisions (including deviations from the spec) and the build plan.
