package com.arrowescape.game.data

import com.arrowescape.game.game.Mood

/**
 * When a full-screen ad may show. Pure (no SDK, clock passed in; the knobs come from [Tuning]) so the rules are unit-tested.
 * Interstitial on Next only if: past the ad-free start, at least [gap] levels since the last ad (shorter in flow, longer
 * after declines), not while struggling (the ad waits for the next calm win), not on a recap level, and outside the
 * cooldown, which any full-screen ad (rewarded included) restarts.
 */
class AdPacer(private val tuning: () -> Tuning = { Tuning() }) {
    private var levelsSinceAd = 0
    var lastFullScreen = 0L
        private set
    private var lastAppOpen = 0L

    private var declines = 0 // rewarded-interstitial "No thanks" in a row: the player wants fewer ads

    /** Levels between ads: every 2nd while in flow (an ad costs least then), every 3rd otherwise, plus 1 per recent decline (max 2). */
    fun gap(mood: Mood) = tuning().let { (if (mood == Mood.FLOW) it.gapFlow else it.gapSteady) + minOf(declines, it.declineMax) }

    /**
     * Would tapping Next after clearing [level] with [stars] show an interstitial? No side effects (used for the nudge).
     * Never while [mood] is STRUGGLING (waits for the next calm win) or when the win dialog already carries the recap
     * ([quiet]): one interruption per break.
     */
    fun interstitialDue(level: Int, stars: Int, now: Long, mood: Mood = Mood.STEADY, quiet: Boolean = false): Boolean {
        val t = tuning()
        return t.interstitialsOn && level >= t.firstLevel && stars >= 2 && mood != Mood.STRUGGLING && !quiet &&
            levelsSinceAd + 1 >= gap(mood) && now - lastFullScreen >= t.cooldownMs
    }

    /** Call on Next. Returns true if an interstitial should show now (the caller then calls [onFullScreen]). */
    fun onNext(level: Int, stars: Int, now: Long, mood: Mood = Mood.STEADY, quiet: Boolean = false): Boolean {
        val due = interstitialDue(level, stars, now, mood, quiet)
        levelsSinceAd++
        return due
    }

    /** An interstitial or app-open ad was shown. */
    fun onFullScreen(now: Long) { lastFullScreen = now; levelsSinceAd = 0 }

    fun onDeclined() { declines++ }
    fun onAccepted() { declines = 0 }

    /** A rewarded video was watched: the player opted in, so forced ads take a break. */
    fun onRewarded(now: Long) = onFullScreen(now)

    /** App-open: only for players past the ad-free start, at most once per [APP_OPEN_GAP_MS], outside the cooldown. */
    fun appOpenDue(veteran: Boolean, now: Long) =
        veteran && tuning().interstitialsOn && now - lastAppOpen >= APP_OPEN_GAP_MS && now - lastFullScreen >= tuning().cooldownMs

    fun onAppOpen(now: Long) { lastAppOpen = now; onFullScreen(now) }

    companion object {
        const val APP_OPEN_GAP_MS = 4 * 3_600_000L
    }
}
