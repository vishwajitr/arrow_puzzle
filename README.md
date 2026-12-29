# Arrow Escape

Tap an arrow and it slides out the way it points, if nothing is in its way. Clear the grid by finding the order.

Kotlin, Jetpack Compose (Material 3), MVVM with StateFlow, DataStore, Navigation-Compose, manual DI. minSdk 24.

## Build

Requires JDK 17 and the Android SDK (platform 37). `local.properties` must contain `sdk.dir=...`.

```bash
./gradlew testDebugUnitTest   # game logic, solver, generator, tutorial levels, generation benchmark
./gradlew assembleDebug       # app/build/outputs/apk/debug/app-debug.apk (Google TEST ads)
./gradlew assembleRelease     # R8-minified, real AdMob ids; unsigned until you add a signingConfig
```

## Publishing

Release signing, store listing text, graphics, Data safety answers and upload steps: `store/LISTING.md`. Privacy policy: `PRIVACY.md`, published at https://github.com/vishwajitr/arrow_puzzle/blob/main/PRIVACY.md (the URL used in Play Console). Bump `VERSION_CODE` in `gradle.properties` for every upload.

## Layout

| Path | What |
|---|---|
| `game/Model.kt` | `Arrow` (cells head-first + direction), `Level`, `Board` occupancy grid |
| `game/Solver.kt` | Greedy solver: removing a free arrow never hurts, so greedy is complete. Returns order + depth |
| `game/Generator.kt` | `DifficultyConfig` table + seeded generator (level N is always the same level) |
| `game/Game.kt` | Pure rules: hearts, mistakes, stars, revive, hint |
| `game/Levels.kt` | Tutorial JSON loader (levels 1–10), else the generator |
| `game/GameViewModel.kt` | Wraps `Game`, emits UI state + one-shot board animation events |
| `ui/Board.kt` | Canvas board: snake movement, bounce-and-shake, hint glow, hit-testing |
| `data/` | DataStore prefs, SoundPool effects, AdMob |

**Solvable by construction.** The generator places arrows one at a time, and each new arrow's exit ray only has to be clear of arrows placed before it. Removing them in reverse order always works. The solver still verifies every level, and the unit tests check levels 11–500 (and a sample of 501–1000). Levels come in blocks of 500: clearing level 500 opens 501–1000, and so on (`Levels.total`); past 500 they stay at the hardest 12x16 setting.

**Shaped boards.** From level 41 on, every even level uses a random (seeded by level, so fixed) silhouette (heart, circle, diamond, cross, hourglass, ring, plus pixel-art cat, fish, rabbit, turtle, star and house; `Shape` in `game/Generator.kt`). Cells outside the shape hold no arrows, but exit rays pass straight through them, so the same construction and solver still apply. From level 131 on, arrows get longer and snakier. Boards fill to a target `density` (75% early, 95% at the top). A second fill pass plugs gaps with arrows that are removed last: their own path may cross anything, but no cell of theirs sits in another arrow's path, so levels stay solvable.

## Styles

Settings → **Style** switches between **Classic** for adults (slim near-black arrows on white, a calm blue accent for the main button and hint glow, outlined controls) and **Playful** (a bright colour per arrow on white, a violet accent, emoji hearts, filled pill buttons). New installs start in **Playful** with the **Dark** theme. Both styles use pure white backgrounds in light mode. It works with the light/dark theme setting. Everything that differs lives in one `Look` in `ui/Theme.kt`, so the screens are shared.

## Tutorial levels

`app/src/main/assets/levels/N.json` is generated from the ASCII designs in `tools/tutorial_levels.py` (uppercase = head, lowercase = body). The script also checks that every level is solvable:

```bash
python3 tools/tutorial_levels.py app/src/main/assets/levels
```

## Sounds

`app/src/main/res/raw/{exit,block,win}.ogg` are synthesized placeholder beeps. To replace one, drop in a short mono `.ogg` with the same name (under 1 s, under 100 KB). Ogg Vorbis is SoundPool's most reliable format:

```bash
ffmpeg -i my_sound.wav -ac 1 -c:a libvorbis -q:a 4 app/src/main/res/raw/exit.ogg
```

## Ads (AdMob)

The real IDs (`ARROW_ADMOB_*`) live in `~/.gradle/gradle.properties`, outside the repo; the project's `gradle.properties` holds Google's test IDs. Release builds use the real ones and warn if they are missing. **Debug builds always use Google's public test IDs**, so you can never click your own real ads, which would get the account flagged.

| Unit | Where |
|---|---|
| Banner | Under the board on the puzzle screen (standard). On Home it is **collapsible** (opens larger, the player collapses it); AdMob forbids collapsible banners during gameplay |
| Interstitial | After a win (on **Next** or **Home**), from level 50, paced by `data/AdPacer.kt` from how the player is doing (`game/Performance.kt`): every 2nd level while in flow (two 3-star wins in a row), every 3rd otherwise, +1 level per recent "No thanks" on a rewarded interstitial (max +2); never right after a 1-star win or a weak last 3 (the ad waits for the next calm win), never on a recap level, at least 30 s after any full-screen ad. When one is due the win dialog says "Short ad next · Remove ads {price}". No interstitial after Daily, Pictures or a skip. Every ad decision is logged as the Firebase event `ad_slot` (mood, due, level) for tuning |
| Rewarded interstitial | Every 2nd due interstitial slot instead offers "Free hint! A short ad starts in 5…" with **No thanks** (AdMob's required opt-out); watching gives 1 hint. Off in a release until `ARROW_ADMOB_REWARDED_INTERSTITIAL_ID` is set |
| Native | A small card (with an "Ad" badge) in the win dialog, except on IQ milestones and when a full-screen ad follows (`ui/NativeAdCard.kt`). Off in a release until `ARROW_ADMOB_NATIVE_ID` is set |
| Rewarded | "Watch an ad for a hint" when out of hints (shows the hint at once; after 20 s without a correct move it pulses as "Stuck?"); "Watch ad: +1 heart" in the out-of-hearts dialog (also when the player has hints); "Skip this level" (ad, or 2 hints); "Perfect! Watch an ad for +2 hints" after a 3-star win. Home's "Free daily gift: 3 hints" needs no ad (an unskippable video for a gift felt like a trap). |
| App open | When returning to the app (warm start), only for players past level 50, at most once per 4 h, never on cold launch or within 30 s of another ad |

**Mediation:** the AppLovin, Meta Audience Network, Unity Ads (plus its SDK, which the adapter no longer pulls in) and Liftoff (Vungle) adapters are included. They do nothing until those networks are added to a mediation group in the AdMob console. Debug builds skip adapter start-up, because Google's test app id carries dummy mediation configs that take about 30 s to time out.

**Daily challenge:** one generated level per local day (level number `Levels.DAILY_BASE + day`, mid-game difficulty), from Home. It is stored apart from the stars, so it never changes the level progress. The first clear each day gives 2 hints, or 3 on every 7th day of a streak. No skip, IQ banner, review prompt or interstitial there.

**Skip level** (from level 11): offered after 60 s without a correct move, or in the out-of-hearts dialog. Pay with a rewarded ad or 2 hint tokens (a hint costs 1, so the hint stays the cheaper way through). A skipped level counts as cleared with 0 stars and can be replayed for stars. No interstitial follows a skip.

**Remote tuning and A/B tests** (`data/Tuning.kt`, Firebase Remote Config): the ad and recap numbers can be changed from the Firebase console without a build. Parameters (defaults in brackets): `ad_first_level` (50), `ad_gap_flow` (2), `ad_gap_steady` (3), `ad_decline_max` (2), `ad_cooldown_s` (30), `recap_every` (3, 0 = off), `interstitials_on` (true; the emergency off switch for interstitials and app-open ads). Values are clamped to safe ranges, fetched at launch (12 h minimum, none in debug) and used from the next launch, so a session never changes rules midway. The user property `stage` (new / mid / veteran) targets A/B tests at players who see ads. Run one ad experiment at a time; judge on day-1/day-7 retention, then ad revenue per user (link AdMob to Firebase).

**Performance recap** (`game/Performance.kt`): every 3rd level cleared in a session, the win dialog shows the last 3 results (stars, average seconds), the 3-star streak or the change vs the previous 3, and a short motivating message (not on milestone levels, which show the Puzzle IQ card). Logged as `recap_shown`.

**Pictures** (Home): small, easy boards shaped like a cat, fish, rabbit, turtle, star, house or heart, picked at random (`Levels.pictures()`, numbered from 2,000,000). Endless; Next gives a new picture with no full-screen ad; no stars, skips or progress.

**Puzzle IQ and sharing** (`data/Share.kt`): every 10th cleared level, the win dialog shows the player's "Puzzle IQ" (a playful score from levels cleared and average stars: 80 at the start, about 116 after the tutorial, capped at 160) with a title (Sharp Thinker, Clever Solver, Puzzle Master, Arrow Genius). X, Facebook and Instagram buttons share a 1080x1080 card image plus a store link straight to that app; if it isn't installed, or with More, the system share sheet opens. Sharing earns nothing (Facebook and Play don't allow rewarded sharing). Logged as the Firebase `share` event.

**Play review:** the Google Play in-app review is requested once per install, 1.5 s after a win on level 15 or later (not on an IQ milestone, so it doesn't cover the share card). There is no "do you like the game?" question first: Google forbids gating, and Play decides whether to show the card at all. It only appears in apps installed from Play (closed test included), not in sideloaded debug builds.

**Remove ads** (`data/Billing.kt`): a one-time Play purchase, product id `remove_ads`. It turns off the banner, interstitials and app-open ads; rewarded videos stay because they are opt-in. Play's purchase list is re-read on every start and resume (that is the restore; Settings also has **Restore purchases**) and cached in DataStore for offline play. Refunds turn ads back on.

**Analytics** (Firebase project `arrows-puzzle-84166`): `app/google-services.json` is needed to build and is kept out of git (download it from Firebase → Project settings → Android app `com.vishwajit.arrowescape`). Firebase logs retention (first_open, session_start, engagement), `ad_impression` once AdMob is linked to Firebase, and `in_app_purchase` itself. The app adds `level_start`, `level_end` (success, stars, mistakes), `hint_used` and `revive` (source token or ad), in `GameViewModel`. To watch events live: `adb shell setprop debug.firebase.analytics.app com.vishwajit.arrowescape`, then Firebase → DebugView.

Ads only load after Google's consent form (UMP) allows them. Settings shows **Ad privacy settings** where the region requires it. Before publishing, add the app's store listing to the AdMob app entry and set up the EU consent message in AdMob → Privacy & messaging.

## Zoom

Pinch the board to zoom 1x to 4x and drag to pan while zoomed; a **Fit** button appears to reset (`ui/Board.kt`: a `graphicsLayer` on the canvas, so taps still hit the right arrow). It resets on every new level.
