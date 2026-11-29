# Android Reading & Audiobook App — Technical Specification

This document is a build spec intended to be handed to a Claude Code session to start implementation.

## Overview & goals

This is a personal Android app that replaces an unused Kindle: one place to read ebooks and listen to audiobooks, with automatic progress tracking and a daily nudge to actually open it.

- **Platform**: Android only (no iOS, no cross-platform framework).
- **Core use case**: maintain a library of ebooks and audiobooks, read/listen with saved position per item, and build a reading habit through notifications and light gamification.
- **Languages**: English and French, switchable in-app (independent of the phone's system language).
- **Theming**: Light / Dark / System, switchable in-app.
- **Non-goals for v1**: no cloud sync, no social features, no store/marketplace for content — this is a local-library reader, not a bookstore.

**App name: Someday Shelf**

The library is organized into three sections, matching the app's actual purpose — moving books out of the unread pile and into active reading:

- **Someday** — unread books, the TBR pile.
- **Reading now** — in progress, with streak/progress shown.
- **Finished** — completed books; this is where the visual bookshelf-of-spines feature lives.

## Tech stack

| Concern | Choice | Why |
| --- | --- | --- |
| Language | Kotlin | Standard for modern native Android |
| UI | Jetpack Compose | Needed for custom page-turn animations and fast iteration; avoid XML layouts |
| Architecture | MVVM + Repository pattern | Standard, testable, keeps reader/player logic out of UI code |
| DI | Hilt | Standard DI for this scale of app |
| Local DB | Room | Library metadata, progress, sessions, settings |
| Ebook engine (EPUB) | Readium Kotlin Toolkit (`org.readium`) | Open-source, handles EPUB parsing, locators (precise resumable position independent of screen/font size), and navigation — this is the hard part, don't rebuild it |
| PDF | Android `PdfRenderer` (built-in) | Renders PDF pages as bitmaps; no extra dependency needed for v1 |
| Audio playback | Media3 (ExoPlayer) + `MediaSessionService` | Background playback, lockscreen/notification controls, playlists |
| Notifications | WorkManager / AlarmManager + `NotificationCompat` | Daily scheduled reminder at a user-configured time |
| Charts (stats screens) | Compose-native charting (e.g. Vico) or hand-rolled Canvas | Weekly/monthly/yearly bar charts |
| Min SDK | API 26 (Android 8.0) | Covers the vast majority of devices; confirm Media3/Readium compatibility |

Project structure suggestion: a single app module is fine to start; split into `core-data`, `core-reader`, `core-audio`, `app` modules only if it starts feeling tangled.

## Data model (Room entities)

**Book** (ebooks: EPUB, PDF, CBZ, TXT)

- `id`, `title`, `author`, `filePath`, `fileType`, `coverPath`
- `dateAdded`, `lastOpenedAt`
- `progressLocator` (Readium locator string, or page number for PDF/CBZ)
- `progressPercent`, `totalPages` (nullable)
- `status` (unread / reading / finished), `finishedAt` (nullable)

**Audiobook**

- `id`, `title`, `author`, `coverPath`, `dateAdded`, `lastPlayedAt`, `status`, `finishedAt`

**AudiobookTrack** (one audiobook can have many tracks — needed for multi-file audiobooks like LibriVox, and for M4B chapters)

- `id`, `audiobookId` (FK), `trackIndex`, `filePath`, `durationMs`, `chapterTitle` (nullable)

**AudiobookProgress**

- `audiobookId`, `currentTrackIndex`, `positionMs`, `playbackSpeed`

**ReadingSession** (the source of truth for all stats — don't compute stats purely from cumulative book progress, it can't answer "this week")

- `id`, `bookId` (nullable), `audiobookId` (nullable), `type` (ebook / audiobook)
- `startedAt`, `endedAt`, `pagesRead` (nullable, ebook only), `durationMs`, `xpEarned`

**UserProgress** (gamification state, single row)

- `totalXp`, `currentLevel`, `currentStreakDays`, `longestStreak`, `lastReadDate`, `currency` (only needed if Phase C shop is built)

**Settings** (Room table or DataStore — DataStore is the more idiomatic choice for simple key-values)

- `language`, `themeMode`, `notificationEnabled`, `notificationTime`, `notificationDaysOfWeek`, `weeklyGoalMinutes` (optional)

## Library & import

- Use Storage Access Framework (SAF) to let the user pick a folder; scan it recursively for supported extensions.
- Extract metadata on import: title/author from EPUB OPF metadata; filename or embedded metadata for PDF; ID3/M4B metadata (track titles, chapters) for audio via Media3's `MediaMetadataRetriever`.
- Extract cover art: the cover image inside the EPUB manifest, or a rendered first page for PDF.
- Library screen: grid/list toggle, filter by status (reading / finished / unread), sort by last opened / title / author.
- Supported ebook formats, in priority order:
  1. **EPUB** — primary format, via Readium.
  2. **PDF** — via `PdfRenderer`.
  3. *(later)* CBZ/CBR (comics/manga, just zipped images — no Readium needed) and plain TXT.
  4. MOBI/AZW3 are intentionally **not** supported natively — convert those to EPUB beforehand (e.g. with Calibre) rather than adding a second parsing library for v1.
- Supported audiobook formats: MP3, M4A/M4B (M4B carries embedded chapters — handle those as virtual tracks), OGG/OPUS, FLAC/WAV (free via ExoPlayer, low priority). Audiobooks split across many files (common with LibriVox) must be supported as a single `Audiobook` with multiple `AudiobookTrack` rows, played back to back.

## Ebook reader

- **EPUB**: Readium's Navigator Fragment renders content; wrap it in a horizontal `ViewPager2` (or use Readium's own paginated navigator) to get the page-turn-on-swipe feel the user wants.
- **PDF**: render each page as a bitmap via `PdfRenderer`, display in a horizontal pager.
- Save the Readium locator (EPUB) or page number (PDF) on every page change, debounced, and on pause/backgrounded — this is what makes "resume exactly where I left off" work regardless of font size or screen changes.
- Reading customization (nice-to-have, natural extension of the Kindle-like experience): font size, font family, line spacing, margins, page theme (white/sepia/black).
- Every page turn should also feed a `ReadingSession` record (see Stats) so weekly/monthly aggregates are accurate.

## Audiobook player

- Media3 ExoPlayer + `MediaSessionService` for background playback and lockscreen/notification controls.
- Playlist = the ordered `AudiobookTrack` rows for one audiobook; supports both multi-file audiobooks (LibriVox-style) and single M4B files with embedded chapters.
- Playback speed control (0.75x–3x) — standard audiobook feature.
- Sleep timer (nice-to-have, low effort with ExoPlayer).
- Persist position (track index + position in ms) every few seconds and on pause/stop, so playback resumes exactly where it left off.
- Each listening period should also feed a `ReadingSession` record (type = audiobook) for stats.

## Settings

- **Language**: English / French toggle. Store the choice in DataStore and apply it as an in-app locale override (`AppCompatDelegate.setApplicationLocales`), so it works independently of the phone's system language.
- **Theme**: Light / Dark / System default.
- **Notifications**: see the dedicated section below.
- *(optional)* Weekly reading goal (minutes or pages), used as a baseline for the recap comparisons.

## Daily reading reminder (push notification)

- Use `AlarmManager` (exact alarm) rather than plain WorkManager if the trigger time must be precise to the minute; WorkManager periodic work is fine if "around that time" is acceptable.
- Settings exposed to the user:
  - Enable/disable toggle.
  - Time picker for the daily trigger time.
  - Optional day-of-week selector (e.g. skip weekends).
  - *(nice-to-have)* Smart suppression: skip the notification on days the user already read/listened, to avoid nagging after the habit is already done.
- Notification copy should rotate through a pool of varied phrases rather than repeating the same line every day (e.g. "Your book is waiting 📖", "15 minutes today keeps the streak alive") — reuse the same phrase-pool mechanism described in the Recap section so this isn't a separate system.

## Stats

- **Pages read** (ebook): this week / this month / this year / all-time.
- **Minutes listened** (audiobook): this week / this month / this year / all-time.
- **Combined time spent** (reading + listening), since pages don't map 1:1 across formats and "total time with a book" is the more honest headline number.
- Simple bar chart per period: daily breakdown within the week, weekly within the month, monthly within the year.
- All of this is computed by aggregating `ReadingSession` rows filtered by date range — don't try to derive "this week's pages" from cumulative `Book.progressPercent`, it can't answer period-scoped questions.

## Weekly / monthly / yearly recap (Spotify-Wrapped style)

- A full-screen, swipeable animated summary shown at the start of a new period, plus a history of past recaps accessible anytime.
- Content per recap: total time read/listened, pages read, books finished, longest streak in the period, and a "reading personality" tag (e.g. night owl / weekend reader / binge reader) inferred from session timing patterns.
- **Comparative flavor stat** (e.g. "you read 3x more than the average person this week"): there's no real dataset for "average human reading time," so this must be built as an honest, clearly fun comparison against a baseline the app defines itself (e.g. a constant like "average reader: \~20 min/day"), not presented as a scientific claim.
- **Phrase-pool system**: store arrays of message templates per stat type (time comparison, streak encouragement, milestone reached, comeback after a gap, etc.), each with placeholders for the actual numbers. A `RecapPhraseSelector` picks randomly from the matching pool while excluding the last N phrases used, so messages stay varied instead of repetitive. This same mechanism powers both the recap screens and the daily notification copy.
- Animations: Compose's `animateFloatAsState` / `AnimatedVisibility` for counters ticking up and bars growing; Lottie if more polish is wanted (e.g. a small celebration animation on a new personal record).

## Gamification

- **Daily streak + multiplier** (Duolingo-style): an XP multiplier that grows with consecutive days read/listened (capped), plus a streak-freeze/grace day so one missed day doesn't erase a long streak.
- **Badges/achievements**: first book finished, 10 books finished, 100 hours listened, finished an 800+ page book, read in 3+ genres, finished a book started 6+ months ago, etc. A static unlockable list, no currency or economy needed.
- **Visual bookshelf**: a screen where a book spine is added each time a book is finished, the shelf getting fuller as the library grows — the visible, satisfying payoff without any avatar or costume system.

### Maybe later: avatar evolution + shop + room decoration

An idea worth revisiting once the above is solid and still feels too thin: a single character that evolves visually with level/XP (e.g. plain reader → scholar → eccentric-genius archetype, designed as an original character rather than referencing an existing copyrighted one), a room that fills with decorations, and a shop where streak/XP currency buys cosmetic unlocks.

This is a full small economy (currency ledger, unlock catalog, equipped-items state, art per stage) and is the single biggest scope item in the whole app. It's also the natural home for the two extra ideas raised — a Duolingo-style push notification "from" the character, and an app icon that changes mood with streak health (technically done via activity-alias icon swapping, which has its own quirks on some Android versions) — both fun, both add their own moving parts. Worth coming back to once the core app is in daily use; not worth blocking v1 on.

## Feedback on the gamification idea & alternative mechanisms

The core instinct — make progress visible and fun — is sound and well-proven (Duolingo streaks, Spotify Wrapped). A few things worth reconsidering before building:

1. **The avatar + shop + room-decoration system is by far the biggest piece of scope in the whole app** — bigger than the ebook reader, bigger than the audiobook player. It's effectively a small inventory/economy system (currency, unlock catalog, equipped-items state, art for every stage). Treat it as a stretch goal (Phase C) after the reader, player, and basic stats actually work.
2. **Referencing a named existing character** (e.g. a specific game character) works as a private mood-board reference, but an **original** evolving character is better than literally copying someone else's IP, even for a personal project — it's more fun to own the design and there's no risk of being stuck trying to redraw someone else's character accurately.
3. **Page-based XP can backfire**: it quietly rewards skimming short/easy books to grind levels. XP should be primarily **time-based**, with pages tracked as a secondary stat but not rewarded as heavily.
4. The "average human" comparison stat is fun but there's no real dataset for "average reading speed of a human" — pick an honest, self-defined baseline and label it clearly as a fun comparison, not a scientific fact.

**Simpler mechanisms that deliver most of the fun for a fraction of the effort** (recommended to ship before the avatar system):

- **Daily streak + multiplier** (Duolingo-style) — already proposed, and the single highest-impact mechanic.
- **Badges/achievements** (first book finished, 100 hours listened, finished an 800+ page book) — no economy needed, just a static unlock list.
- **A visual bookshelf that fills with book spines as books are finished** — same payoff as the "room full of books" idea, much cheaper to build (no outfits, no currency, just one illustration that gets denser over time).
- **A growing plant/tree instead of a character** — even lower art burden than an avatar with costume stages, same "watch it grow" payoff.

## Suggested build order

1. Core data layer (Room entities) + library screen (import via SAF, list, metadata extraction).
2. Ebook reader: EPUB via Readium, horizontal pager, progress save/resume.
3. PDF reader (PdfRenderer).
4. Audiobook player (Media3/ExoPlayer), progress save/resume, multi-track support.
5. Settings: language switch, theme switch.
6. Daily notification reminder (with configurable time/days).
7. Stats screen: session tracking + period aggregates (week/month/year/all-time).
8. Weekly/monthly/yearly recap screens, with the phrase-pool system.
9. Gamification Phase A: XP, streaks, levels, badges.
10. Gamification Phase B: evolving character + bookshelf visualization.
11. Gamification Phase C (optional stretch): shop/customization economy.
