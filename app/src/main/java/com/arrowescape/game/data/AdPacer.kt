package com.arrowescape.game.data

/**
 * When a full-screen ad may show. Pure (no SDK, clock passed in) so the rules are unit-tested.
 * Interstitial on Next only if: past the ad-free start, at least [MIN_LEVELS_BETWEEN] levels since the last ad, not the
 * first level of this session, not right after a struggle (1 star: the ad waits for the next calm win), and outside the
 * cooldown, which any full-screen ad (rewarded included) restarts.
 */
class AdPacer {
    private var levelsSinceAd = 0
    private var levelsThisSession = 0
    var lastFullScreen = 0L
        private set
    private var lastAppOpen = 0L

    /** Would tapping Next after clearing [level] with [stars] show an interstitial? No side effects (used for the nudge). */
    fun interstitialDue(level: Int, stars: Int, now: Long) =
        level >= FIRST_LEVEL && stars >= 2 &&
            levelsSinceAd + 1 >= MIN_LEVELS_BETWEEN && levelsThisSession + 1 >= SESSION_WARMUP &&
            now - lastFullScreen >= COOLDOWN_MS

    /** Call on Next. Returns true if an interstitial should show now (the caller then calls [onFullScreen]). */
    fun onNext(level: Int, stars: Int, now: Long): Boolean {
        val due = interstitialDue(level, stars, now)
        levelsSinceAd++
        levelsThisSession++
        return due
    }

    /** An interstitial or app-open ad was shown. */
    fun onFullScreen(now: Long) { lastFullScreen = now; levelsSinceAd = 0 }

    /** A rewarded video was watched: the player opted in, so forced ads take a break. */
    fun onRewarded(now: Long) = onFullScreen(now)

    /** App-open: only for players past the ad-free start, at most once per [APP_OPEN_GAP_MS], outside the cooldown. */
    fun appOpenDue(veteran: Boolean, now: Long) =
        veteran && now - lastAppOpen >= APP_OPEN_GAP_MS && now - lastFullScreen >= COOLDOWN_MS

    fun onAppOpen(now: Long) { lastAppOpen = now; onFullScreen(now) }

    companion object {
        const val FIRST_LEVEL = 20 // ad-free start (tutorial + 10 levels): first impressions drive D1 retention
        const val MIN_LEVELS_BETWEEN = 3
        const val SESSION_WARMUP = 2
        const val COOLDOWN_MS = 90_000L // ponytail: fixed caps; tune from AdMob impressions per user
        const val APP_OPEN_GAP_MS = 4 * 3_600_000L
    }
}
