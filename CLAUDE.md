# CLAUDE.md — Someday Shelf

Personal Android app: read ebooks (EPUB, PDF, CBZ, TXT) and listen to audiobooks,
with progress tracking, stats, recaps, a daily reminder and light gamification.
The full product spec is [docs/SPEC.md](docs/SPEC.md). This file holds the **working rules**,
the **technical decisions** (including the places where we deliberately depart from the spec) and the **plan**.
Keep it up to date in the same commit as the change it describes.

---

## 1. Working rules (non-negotiable)

### Per-feature workflow
Every feature in the plan (§4) goes through these steps, in order:

1. **Implement** on `main`, scoped to that one feature. Don't slip unrelated refactors in.
2. **Build gate**: `./gradlew assembleDebug lintDebug` must pass. Kotlin warnings are errors
   (`allWarningsAsErrors = true`), and lint must report no errors. If a warning really can't be avoided,
   suppress it at the narrowest scope and leave a comment explaining why.
3. **Device check**: if `adb devices` lists a device (the user's phone over USB, or failing that the `Pixel_10_Pro` emulator):
   install, launch, exercise the feature (driven with `adb shell input` / `uiautomator dump`),
   capture `screencap`, and check `logcat` for `FATAL EXCEPTION` / ANR. Keep screenshots in the
   scratchpad, never in the repo. If no device is available, write `Device check: not performed` in the commit.
4. **Self-review** of the full diff (`git diff --staged`) against this checklist, then fix what it turns up and re-run the build gate:
   - Incorrect behavior, missing requirements from SPEC.md, edge cases (empty library, missing/moved
     file, revoked SAF permission, corrupt file, 0-length audio, midnight/timezone boundaries, process death).
   - Security: no exported components without reason, no logging of file contents/URIs at info level,
     zip/path traversal in archives, intents validated.
   - Performance regressions (main-thread I/O, unbounded bitmaps, N+1 queries, recomposition storms),
     race conditions (concurrent progress writes, service/UI lifecycle), backward compatibility breaks
     (Room schema needs a migration, DataStore key renames, persisted URI formats).
   - Unnecessary complexity, duplicate logic, dead code, debug artifacts (`println`, `Log.d` spam, TODO without plan, commented-out code).
5. **Commit**: one commit per feature, Conventional Commits style (`feat(reader): …`, `chore: …`, `fix: …`).
   The body includes a short `Review:` paragraph (what the review found and fixed) and a `Device check:` line.
   Tick the feature in §4 within the same commit.
6. **Push** to `origin main` once the commit is in.

### Code rules
- Kotlin + Jetpack Compose only, with no XML layouts. The one exception is the XML resources Android requires (strings, themes for the splash/window, locale config, file provider paths).
- MVVM + Repository. Composables receive state and lambdas and never touch a DAO, a Context-based API or a player directly.
  ViewModels expose `StateFlow<UiState>`. Repositories own all I/O, and that I/O runs on injected dispatchers.
- Every user-visible string goes in `res/values/strings.xml` **and** `res/values-fr/strings.xml`. Never hardcode a string.
  In French use the typographic apostrophe `’` (correct typography, and it needs no escaping), plus `…` and a space before `: ; ? !`.
- Hilt for DI, and no manual singletons.
- Logging goes through Timber only (no `android.util.Log`), and the tree is planted in debug builds only. Log at `w`/`e` for failures and never log file contents or full URIs.
- No unit tests for now (user decision). Keep the code testable anyway: pure logic (streak, XP, stats bucketing, phrase selection, personality) lives in plain classes with no Android dependency.
- **Room schema changes always ship with a migration.** The user installs on a real phone throughout development, so a destructive migration would wipe their library and stats. Schemas are exported to `app/schemas/`.
- Files are referenced by their SAF `content://` URI and are **never copied** into app storage. Covers and derived thumbnails are the exception and live in `filesDir/covers/`.

### When to stop and ask the user
- A spec requirement turns out to be infeasible or needs a stack change.
- A device-check failure I can't diagnose after a reasonable attempt.
- Anything destructive outside the repo (for example deleting files on the phone).

---

## 2. Environment
- Windows 11, JDK 17 (`C:\Program Files\Java\jdk-17`), Android SDK at `%LOCALAPPDATA%\Android\Sdk`
  (platforms 34/36/36.1/37, build-tools 34–36), emulator AVD `Pixel_10_Pro`.
- Remote: `origin` = github.com/ClementAGIL/someday-shelf, working branch `main`.
- Test phone: Xiaomi (HyperOS), Android 16 / API 36, 1200×2608. "Install via USB" and
  "USB debugging (Security settings)" are enabled, so `adb install` and `adb shell input` work.
- Debug build application ID: `com.clementagil.somedayshelf.debug`
  (launch with `adb shell am start -n com.clementagil.somedayshelf.debug/com.clementagil.somedayshelf.MainActivity`).
- Shell gotchas: in Git Bash, set `MSYS_NO_PATHCONV=1` for `adb shell` commands that take `/sdcard/...` paths.
  The Bash tool collapses `\\` in heredocs, so write any file that contains backslashes with the Write tool.
- **The test phone is the user's personal phone.** Send every tap, swipe or key press through a helper that first checks that
  `com.clementagil.somedayshelf` has window focus (`dumpsys window | grep mCurrentFocus`) and aborts otherwise. Never send raw
  `adb shell input` coordinates "as a fallback": a mis-sequenced Back once landed a tap on the home screen and opened the Clock app.
  System UI that the app opens itself (folder picker, permission dialogs) is the only allowed exception.
- **Never write the app database through `adb shell ... < file`**: the stdin copy came out truncated, Room saw a corrupt
  file and recreated an empty database (the library was restored from a pulled backup). Prefer real app usage to
  synthetic rows; if a database file must be replaced, stop the app, `adb push` to `/data/local/tmp`, then `run-as ... cp`,
  and always keep the pulled `.db` + `-wal` pair as a backup first.
- Test content for device checks (public-domain EPUB/PDF/LibriVox MP3) is pushed to
  `/sdcard/Download/SomedayShelfTest/` on the device, and never committed.

---

## 3. Technical decisions

### Stack (latest stable versions as of 2026-11-29; pinned in `gradle/libs.versions.toml`)
| Concern | Choice |
| --- | --- |
| Build | AGP 9.5.x (built-in Kotlin), Kotlin 2.4.21, KSP 2.3.x, Gradle version catalog |
| SDK | minSdk 26, compileSdk 37.2 (required by current androidx), targetSdk 36 (= the test phone, Android 16) |
| Gradle | 9.9.3 wrapper |
| UI | Compose BOM 2026.11.01, Material 3, Navigation Compose 2.10 with type-safe `@Serializable` routes |
| DI | Hilt 2.60.x (+ hilt-work, hilt-navigation-compose) |
| DB | Room 2.8.x with exported schemas |
| Settings | DataStore Preferences |
| EPUB + CBZ | Readium Kotlin Toolkit 3.4.0 (shared, streamer, navigator) |
| PDF | Platform `PdfRenderer` |
| Audio | Media3 1.11.x (ExoPlayer, session) |
| Background | WorkManager 2.12 (library scan, daily reminder) |
| Images | Coil 3 (covers) |
| Logging | Timber (debug tree only) |
| Desugaring | core library desugaring (required by Readium) |
| Charts | Hand-rolled Compose `Canvas` bar chart (no chart dependency) |

### Package layout (single `app` module, package `com.clementagil.somedayshelf`)
```
core/          database (entities, DAOs), di (Hilt modules incl. Readium), model, util
data/          repositories: library, settings, reading progress, audiobooks
library/       library UI + items; folders/ (SAF folders UI); scan/ (walker, scanner worker); metadata/ (covers, EPUB/PDF/audio, MP4 chapters)
reader/        common/ (chrome, settings sheet); readium/ (Fragment host + restoration); epub/; paged/ (PageSource, PDF+CBZ pager); pdf/; txt/
sessions/      ReadingSessionTracker (actor) + factory
player/        PlaybackService, playlist builder, PlayerConnection, player UI, mini-player, sleep timer
settings/      settings UI (theme, language, reminder)
reminder/      scheduler + worker
phrases/       phrase pools + RecapPhraseSelector (reminder & recap)
stats/         StatsCalculator + stats UI
recap/         RecapCalculator, repository, recap UI + history
gamification/  GamificationEngine/Repository, badges, profile, bookshelf (Shelf tab)
ui/            theme (brand colours), shared components (covers, charts, durations), navigation (routes, deep links, root),
               splash/ (animated launch splash)
```

### Decisions and deviations from SPEC.md
1. **EPUB pagination**: use Readium's own paginated `EpubNavigatorFragment`, not a `ViewPager2` wrapper.
   Readium already paginates with swipe, and wrapping it in a pager breaks its locators and gestures.
   It is hosted by `ReadiumNavigatorHost` (a `FragmentContainerView` with a fixed ID, plus manual transactions), and the activity is an `AppCompatActivity`.
   **Restoration:** `MainActivity` installs `NavigatorRestorationFactory` (Readium dummy factories) before `super.onCreate` and calls
   `removeRestoredNavigator` right after it, because a restored dummy throws if it is resumed. The host then adds a fresh navigator with
   the ViewModel's latest locator. Every new Readium navigator type must be added to both.
2. **CBZ: parsed by Readium, rendered by our own paged reader.** Readium parses CBZ natively, so there's no custom zip code and no
   zip-traversal risk. Pages are decoded with subsampling (`ComicPageSource`) and shown in the same Compose pager as PDF
   (`reader/paged`: `PageSource`, `PagedReaderViewModel`, `PagedReaderDestination`). Readium's `ImageNavigatorFragment` was
   tried and rejected: its PhotoView pages swallow swipe gestures when hosted in Compose. CBR is out of scope (it would need a RAR library).
3. **TXT**: our own Compose reader. `TxtPaginator` measures bounded chunks with `TextMeasurer`. Pages start at line starts,
   and paging backward re-measures the text before the current page. The position is a character offset in `progressLocator`,
   so it survives font-size changes. The text is decoded as UTF-8, falling back to Windows-1252, and BOM and CR line endings are normalized.
   **Hard-wrapped text** (Gutenberg style, most lines 55–80 characters) is unwrapped within paragraphs by `HardWrapUnwrapper`. Offsets refer to the
   unwrapped text, so changing that heuristic shifts saved TXT positions. For stats, a "page" is a virtual 1,500-character page.
   Files over 10 MB are rejected at import and read with a bounded buffer. OpenDyslexic is loaded from Readium's bundled assets.
4. **Language**: `AppCompatDelegate.setApplicationLocales` is the **only** source of truth,
   persisted through `autoStoreLocales` (API < 33) or the system (API 33+). The spec says to also store it in DataStore,
   but we deliberately don't: a second copy would drift as soon as the user changes the per-app language in system settings.
5. **Reminder**: WorkManager, approximate timing (user decision). It's implemented as a self-rescheduling
   `OneTimeWorkRequest` with `initialDelay` set to the next enabled day/time (unique work: `REPLACE` on settings change; the running worker appends its successor with `APPEND_OR_REPLACE`, since replacing would cancel itself),
   because periodic work can't be anchored to a clock time. On fire it checks the enabled days and smart suppression (the user already read today),
   picks the copy from the phrase pool, and reschedules itself. `POST_NOTIFICATIONS` is requested when the reminder is enabled (API 33+).
   A reminder more than 2 h off its scheduled time (phone off, Doze) is skipped. It's rescheduled on settings changes, at app start and after every run.
   Tapping it opens the most recent in-progress book or audiobook (`DeepLinks`: validated extras on `MainActivity`).
   Known limitation: on API < 33 the worker's application context may use the system language rather than the in-app one.
   Device testing: WorkManager jobs live in a namespace, so force-run them with `cmd jobscheduler run -f -n androidx.work.systemjobscheduler <pkg> <id>`.
6. **Audiobook grouping**: every folder that directly contains audio files is one `Audiobook`, with tracks sorted by
   track-number tag, then by natural filename order. A loose audio file in the root folder becomes its own audiobook,
   and so does **every `.m4b`**: an M4B is a complete book by convention, and people often keep many of them in one directory.
   For a folder book the title is the **folder name** (the user's own label; album tags are often a collection name such as
   LibriVox "Weekly Poetry"). For standalone files the title comes from the album tag, then the title tag, then the filename. The author comes from the album-artist/artist tag.
   Cover: the first embedded picture, else a `cover|folder|front|albumart.(jpg|png|webp)` image in the folder.
   Metadata extraction is versioned (`LibraryScanner.METADATA_VERSION`, with the applied version stored in DataStore): bumping it re-extracts the whole library once.
7. **M4B chapters as virtual tracks**: `AudiobookTrack` gets extra `startOffsetMs` / `endOffsetMs` columns, which aren't in the spec.
   Several tracks can share one `filePath`, and playback uses `MediaItem.ClippingConfiguration`. Chapters come from a
   small MP4 box parser (Nero `chpl` atom, then the QuickTime chapter text track). If neither yields chapters, the file is one track.
8. **Extra data columns, not in the spec**: `Book.firstOpenedAt` (for the "finished a book started 6+ months ago" badge),
   `Book.subjects` (EPUB `dc:subject`, for the 3+ genres badge), `Book.isMissing` / `Audiobook.isMissing`
   (the file has disappeared from the folder: keep the history and grey it out), `UnlockedBadge` table, `LibraryFolder` table
   (persisted tree URIs), `UserProgress.streakFreezes`.
9. **Whole schema up front**: every entity, including stats and gamification, is created in the data-layer commit,
   so later features need few or no migrations.
10. **Session tracking**: each session row is inserted when it starts and updated as a heartbeat every 30 s, so a crash loses at most 30 s.
    An ebook session ends on pause/background or after 5 min with no page turn, counting the time up to the last turn.
    Sessions under 10 s are never written (the row is inserted at 10 s). `pagesRead` counts newly reached pages beyond the session's
    start page. For EPUB a "page" is a **Readium position** (a fixed span of text, like a print page), not a screen swipe,
    so page stats don't depend on font size. PDF/CBZ pages are real pages. The tracker is an actor (`ReadingSessionTracker`):
    events are processed sequentially on the application scope, and the owner calls `release()` when done.
    An audiobook session is one continuous playing period. A session that spans midnight is attributed to its start day.
11. **Status transitions**: unread → reading on first open. Reading → finished when progress reaches 98% or more (ebook) or playback hits
    `STATE_ENDED` on the last track (audiobook), or when the user marks it manually. Both directions can be undone manually.
12. **Weeks start on Monday** (ISO) for stats and recaps, with dates in the device's current zone.
13. **XP is time-based**: 1 XP per active minute × streak multiplier (1.0 + 0.1 per streak day, capped at 2.0), plus a
    50 XP bonus per finished book. Pages earn no XP. Level *n* requires `50·n·(n+1)` cumulative XP.
    A streak day needs at least 5 minutes of reading or listening. One streak freeze is earned per 7 consecutive days (max 2), and a missed day
    uses one up automatically. **Gamification state is computed, not accumulated:** `GamificationEngine` (pure) recomputes XP, level, streak
    and freezes from the full session history whenever sessions or finished books change (`GamificationRepository`, debounced, writing
    only the diffs), so backfilling is automatic and the state self-heals. A session's multiplier comes from the streak carried into its day.
    The XP bonus counts the books *currently* finished. Today never breaks a streak because the day isn't over.
14. **Comparison baseline**: a constant "average reader" of 20 min/day, always labelled as a fun comparison.
    **Personality** (`RecapCalculator.personality`, first match wins): binge reader (average session of 45 min or more), night owl (at least 50 % of the time
    starting 21:00–04:59), early bird (05:00–08:59), weekend reader (at least 60 % on Sat/Sun), steady reader (active on at least 70 % of days), otherwise explorer.
15. **Phrase pools** live in `string-array` resources (en + fr) per category. `RecapPhraseSelector` excludes the
    last N = 3 used indices per pool, and that history is stored in DataStore.
16. **Recaps** are computed on demand from `ReadingSession` rows; nothing is snapshotted. On launch, if the most recently completed
    week/month/year has data and hasn't been seen yet (tracked in DataStore), the recap is shown full-screen.
17. **Backup**: `allowBackup=false`. SAF URI grants don't survive a restore, and cloud sync is a non-goal.
18. **Removing items**: only *missing* items can be removed from the library (present files would come back on the next scan,
    and an exclusion list would need a schema change). To drop a present book, remove the file or its folder. Sessions are always kept.
19. **Placeholder tags** ("Unknown", "Various Artists", …) are treated as absent metadata.
20. **Weekly goal**: an optional time goal (reading + listening, presets 30 min–5 h) in DataStore. It's shown on the Stats week view
    and used as a baseline in weekly recaps ("you reached x% of your goal"). It earns no XP, because XP stays purely time-based (decision 13).
21. **Debug builds only** for now; no release signing or R8 configuration yet.
22. **Volume-key paging** is handled in `MainActivity.dispatchKeyEvent` (the EPUB WebView keeps focus, so Compose key
    modifiers never fire). The reader on screen registers a `VolumeKeyHandler` through `VolumeKeyPaging` while the
    opt-in setting is on; held keys don't auto-repeat, and key-ups are consumed so the volume panel never appears.
    Reader preferences that apply to every reader (volume keys, brightness) live in `ReaderSettings`, and the PDF/CBZ
    reader shows the settings sheet without its typography sections.
23. **Celebrations** replace the badge snackbar. `GamificationRepository.celebrations` emits, in order, the books that just became
    finished (detected by diffing the finished set between recomputations, so nothing fires for what was finished at app start)
    and then the badges they unlocked. `CelebrationsViewModel` (activity-scoped, at most 5 queued) shows them one at a time in
    `CelebrationOverlay`, above every screen including the readers. Animations run on one frame clock read inside draw/layer
    lambdas (no per-frame recomposition), and confetti follows analytic paths. A book finished while
    no activity exists is caught on the next launch instead: a persisted `celebrated_until` mark (DataStore) advances as
    celebrations are dismissed, and anything finished/unlocked after it gets one short snackbar ("while the app was closed").
    The mark starts at "now" on the first launch with the feature, so history is never reported as missed.
24. **Brand**: the cobalt icon (`docs/brand/someday-shelf-FINAL-cobalt.svg`) drives the launcher icon (adaptive foreground +
    monochrome layer generated from its geometry), the colour scheme (`ui/theme/Color.kt`: cobalt primary, sunflower
    accents, cream/paper surfaces; light and dark) and the splash. **Splash**: `ui/splash/AnimatedSplash.kt` implements
    `docs/brand/SPLASH_SPEC.md` ("Shelf build, tossed badge", 3.3 s, one `SPEED` constant). Deviation from the spec: the
    system splash shows the cobalt background only (blank icon), because the animation starts from an empty shelf and a
    static icon first would vanish and rebuild. It plays on cold starts only (not when a notification opens a book), can be
    tapped to skip, is skipped when system animations are off, and the app composes behind it. Title font: Fraunces
    (variable, SIL OFL, `res/font/fraunces.ttf`, licence in `assets/licenses/`).

---

## 4. Plan (one commit per item, ticked when committed)

- [x] 0. `docs`: README, CLAUDE.md (rules, decisions, plan), spec moved to `docs/SPEC.md`
- [x] 1. `chore`: project scaffold. Gradle wrapper, version catalog, Hilt application, `AppCompatActivity` + Compose,
      Material 3 theme (light/dark/system, wired to a default for now), navigation shell (Library / Stats / Shelf / Settings),
      en/fr string skeleton, locale config, launcher icon
- [x] 2. `feat(data)`: Room database with every entity, DAOs, exported schema v1, DataStore settings repository
- [x] 3. `feat(library)`: SAF folder picker + persisted permissions (reject folders nested in or containing an existing one), scanner `CoroutineWorker` (recursive scan,
      add/update/mark missing, audiobook grouping), rescan, folder management
- [x] 4. `feat(library)`: metadata & cover extraction. EPUB/CBZ via Readium (title, author, subjects, cover); PDF filename + first page;
      audio tags, embedded art, duration, M4B chapter parsing into virtual tracks
- [x] 5. `feat(library)`: library UI with Someday / Reading now / Finished sections, grid/list toggle, sort (last opened/title/author),
      status filter, item actions (mark finished/unread, remove), empty and permission-lost states
- [x] 6. `feat(reader)`: EPUB reader (Readium paginated navigator), debounced locator save + save on pause, resume, status transitions
- [x] 7. `feat(reader)`: reading preferences (font size, family, line spacing, margins, white/sepia/black page theme)
- [x] 8. `feat(sessions)`: `ReadingSession` tracker (heartbeat, idle cutoff, page counting) wired into the EPUB reader
- [x] 9. `feat(reader)`: PDF reader (PdfRenderer, horizontal pager, serialized renderer, bitmap LRU cache, pinch zoom), progress + sessions
- [x] 10. `feat(reader)`: CBZ reader (Readium parsing, shared Compose paged reader with PDF), progress + sessions
- [x] 11. `feat(reader)`: TXT reader (TextMeasurer pagination, char-offset position), progress + sessions
- [x] 12. `feat(player)`: Media3 `PlaybackService`, multi-track playlist (including clipped M4B chapters), player UI, speed 0.75–3×,
      chapter list (clamp a stored track index after a rescan shrank the list), position persistence (every 5 s + on pause/stop), resume, notification/lockscreen controls
- [x] 13. `feat(player)`: sleep timer, mini-player on main screens, listening sessions, finished detection
- [x] 14. `feat(settings)`: settings screen with language EN/FR (in-app locale), theme Light/Dark/System
- [x] 15. `feat(reminder)`: phrase-pool system + `RecapPhraseSelector`, daily reminder (enable, time, days of week, smart suppression),
      permission flow, tap opens the current book
- [x] 16. `feat(stats)`: aggregates (pages, minutes listened, combined time) for week/month/year/all-time, Canvas bar charts
- [x] 17. `feat(recap)`: weekly/monthly/yearly recap (swipeable, animated counters/bars), personality tag, fun comparison,
      auto-show on a new period, recap history
- [x] 18. `feat(gamification)`: XP, levels, streak + multiplier + freezes, backfill from history, profile header
- [x] 19. `feat(gamification)`: badges (static catalogue, evaluator, unlock notification/snackbar, badges screen)
- [x] 20. `feat(gamification)`: visual bookshelf of finished-book spines
- [x] 21. `chore`: final polish pass (accessibility labels, edge-case sweep, README feature status)

### Improvements round (after v1)
- [x] 22. `feat(library)`: "Continue" card at the top of the library (most recent in-progress book/audiobook, one tap to resume)
- [x] 23. `feat(reader)`: in-book navigation: EPUB table of contents + draggable progress bar in every reader
- [x] 24. `feat(goals)`: weekly reading goal (settings + progress on the Stats week view)
- Proposed, not scheduled: EPUB bookmarks & highlights, home-screen widget (streak + resume).

### Improvements round 2 (simple additions)
- [x] 25. `feat(reader)`: keep the screen on while reading (released after 10 min without a page turn)
- [x] 26. `feat(reader)`: volume keys turn pages (opt-in, every reader)
- [x] 27. `feat(reader)`: in-reader brightness slider (window-only, "system" by default)
- [x] 28. `feat(library)`: search the library by title/author
- [x] 29. `feat(library)`: time-left estimate on cards (exact for audiobooks, own pace for ebooks)
- [x] 30. `feat(player)`: smart rewind on resume after a pause (opt-in setting)
- [x] 31. `feat(gamification)`: celebration animations (badge unlock, finished book closing onto the shelf)

### Round 3 (user feedback)
- [x] 32. `fix(player)`: a finished audiobook no longer lingers in the mini-player
- [x] 33. `fix(player)`: player controls only act on the book of their own screen; switching books never auto-plays
- [x] 34. `feat(reader)`: on-screen volume buttons in readers while the volume keys turn pages and audio plays
- [x] 35. `feat(gamification)`: "while the app was closed" message for missed finishes/badges
- [x] 36. `feat(gamification)`: spine width from length (log scale), more height variety, ▶ badge on audiobooks
- [x] 37. `feat(gamification)`: per-book story sheet when tapping a spine

### Brand round
- [x] 38. `feat(brand)`: cobalt launcher icon (adaptive + themed + notification)
- [x] 39. `feat(theme)`: cobalt / sunflower / cream colour scheme
- [x] 40. `feat(splash)`: animated "Shelf build, tossed badge" splash

### Global code review (fixes)
- [x] 41. `fix(progress)`: a book reopened at its end (or an audiobook saved at its end) no longer re-finishes itself
- [x] 42. `fix(library)`: a new book's metadata is extracted before its row is inserted (no file-name titles after a cancelled scan)
- [x] 43. `fix(reader)`: zero-size PDF pages and very tall comic pages can't crash or exhaust memory
- [x] 44. `fix(reminder)`: a late-evening reminder delivered after midnight is no longer dropped
- [x] 45. `fix(reminder)`: the reminder worker appends its successor instead of cancelling itself
- Known minor points left as is: the Stats "previous period" arrow refreshes only on a period change; a scan cancelled right
  after inserting a new book can lose that book's cover (never its title); `DeepLinks` is a hand-made global object.

**Out of scope for this run:** evolving character / plant (Phase B), shop economy (Phase C), cloud sync, MOBI/AZW3, CBR.
