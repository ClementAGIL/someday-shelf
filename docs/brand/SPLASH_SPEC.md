# Someday Shelf: splash animation spec ("Shelf build, tossed badge", 3.3 s)

Implement this in Kotlin with Jetpack Compose. `splash-reference.html` is the browser prototype (open it in a browser; the chosen card is **"Shelf build, tossed badge"**, id `c6` in the code). This spec is the source of truth for values.

## Colors
| Token | Cobalt | Emerald |
|---|---|---|
| Screen background (`sbg`) | `#28468A` | `#1F7555` |
| Book cream (`book`) | `#F7EEDA` | `#F7EEDA` |
| Sunflower accent (`acc`) | `#F8BC2C` | `#F8BC2C` |

The app ships with one of the two backgrounds; the rest is identical.

## Design space
- Draw everything in a **512 × 512 icon space**, then apply the content transform
  `translate(256, 256) · scale(1.4) · translate(-256, -268)`.
- All coordinates below are in the **untransformed shape space** (before that content transform).
- Splash layout (prototype phone 360 × 760): icon box 300 × 300 at x 30, y 200; title centered at x 180, baseline y 575.
- Title: "Someday Shelf", Fraunces SemiBold 30, color `book`.

## Shapes (each animated around its pivot)
| Shape | Pivot (x, y) | Rect relative to pivot | Color | Rest transform |
|---|---|---|---|---|
| Book 1 | (176, 356) bottom center | x -26, y -160, w 52, h 160, r 3 | book | none |
| Book 2 | (238, 356) bottom center | x -28, y -200, w 56, h 200, r 3 | acc | none |
| Book 3 | (305.3, 356) bottom-left corner | x 0, y -170, w 52, h 170, r 3 | book | rotate -12° |
| Shelf | (258, 371) center | x -128, y -11, w 256, h 22, r 2 | acc | none |
| Play badge | (342, 314) center | circle r 42, fill acc, stroke `sbg` 8 | acc | none |
| Play triangle | badge center | path M-14,-22 L-14,22 L22,0 Z, fill+stroke `sbg` 6, round join | sbg | none |

Books sit 4 units above the shelf; book 3's top-left corner is 4 units from book 2.

## Timeline (ms)
| Start | Duration | Element | Animation |
|---|---|---|---|
| 0 | 500 | Shelf | scaleX 0 → 1.04 (75%) → 1 |
| 320 | 720 | Book 1 | **drop** |
| 450 | 720 | Book 2 | **drop** |
| 580 | 720 | Book 3 | **drop** (held upright at rotate 0 until the tip) |
| 1120 | 560 | Book 3 | **tip**: rotate 0 → -15° (55%) → -10° (80%) → -12°; first segment ease-in |
| 1250 | 2000 | Badge | **toss, bounce, roll** (below) |
| 2800 | 520 | Title | opacity 0 → 1, translateY 18 → 0 |

Default easing for simple tweens: `cubic-bezier(0.2, 0.8, 0.2, 1)`.

### Drop (per book, pivot at bottom)
| Progress | Transform | Easing to next |
|---|---|---|
| 0 | translateY -480 | cubic-bezier(0.5, 0, 1, 0.6) (fall accelerates) |
| 0.55 | translateY 0, scale 1, 1 | linear |
| 0.70 | scale 1.10, 0.86 (squash) | linear |
| 0.85 | translateY -14, scale 0.96, 1.04 | linear |
| 1.0 | rest | |

### Badge: toss, one bounce, roll right, roll back (2000 ms)
Translation is relative to the badge's rest position. Rotation = `x × 1.364°` (distance / radius 42, so it truly rolls). Keyframes marked "squash" use `translateY(y + 5) · scale(1.12, 0.88)`.

| Progress | x | y | Squash | Easing to next |
|---|---|---|---|---|
| 0.00 | -420 | -150 | | ease-in (thrown, falling onto the shelf) |
| 0.20 | -185 | 0 | | ease-out (lands on the shelf, near book 1) |
| 0.24 | -178 | 0 | yes | ease-out |
| 0.32 | -156 | -42 | | ease-in (single bounce apex) |
| 0.40 | -136 | 0 | | ease-out |
| 0.43 | -130 | 0 | yes | ease-in-out |
| 0.74 | 48 | 0 | | ease-in-out (nearly past the shelf's right end) |
| 0.88 | -6 | 0 | | ease-out |
| 1.00 | 0 | 0 | | |

The badge is drawn in front of the books. It starts off-screen on the left.

## Compose notes
- One `Animatable` per animated value, launched in a `LaunchedEffect` with `delay()` for the start times; `keyframes { }` specs for drop, tip and badge.
- Draw with `Canvas` (`drawRoundRect`, `drawCircle`, `drawPath`) inside `withTransform { translate; rotate; scale }` around each pivot; or use `graphicsLayer` with `transformOrigin` on separate composables.
- Keep one `SPEED` constant multiplying all durations and delays so the global pace can be tuned.
- Android 12+: the system splash shows the static icon first (`core-splashscreen`, `installSplashScreen()`), then hand off with `setOnExitAnimationListener` / `setKeepOnScreenCondition` to this Compose animation, then navigate to the dashboard.
- Respect "Remove animations" (`Settings.Global.ANIMATOR_DURATION_SCALE == 0`): show the final frame and go straight to the app.
- Icon assets: `someday-shelf-FINAL-cobalt.svg`, `someday-shelf-FINAL-emerald.svg` (import via Android Studio → Vector Asset).
