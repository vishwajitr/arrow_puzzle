package com.arrowescape.game.data

/**
 * Ad and recap knobs, changeable from the Firebase console (Remote Config / A/B Testing) without a new build.
 * Defaults are the shipped behaviour, so nothing changes until a value is set there.
 */
data class Tuning(
    /** Interstitials and app-open ads start after this level. */
    val firstLevel: Int = 50,
    /** Levels between interstitials while in flow / otherwise. */
    val gapFlow: Int = 2,
    val gapSteady: Int = 3,
    /** Extra levels added per recent "No thanks" on a rewarded interstitial, at most this many. */
    val declineMax: Int = 2,
    val cooldownMs: Long = 30_000L,
    /** Recap card every N cleared levels; 0 turns it off. */
    val recapEvery: Int = 3,
    /** Emergency off switch for interstitials and app-open ads (rewarded stays: opt-in). */
    val interstitialsOn: Boolean = true,
) {
    /** The console can be mistyped: keep every value in a range that can't spam players or break the game. */
    fun clamped() = Tuning(
        firstLevel.coerceIn(10, 1000), gapFlow.coerceIn(1, 10), gapSteady.coerceIn(1, 10), declineMax.coerceIn(0, 5),
        cooldownMs.coerceIn(10_000L, 600_000L), if (recapEvery <= 0) 0 else recapEvery.coerceIn(2, 20), interstitialsOn,
    )

    companion object {
        const val FIRST_LEVEL = "ad_first_level"
        const val GAP_FLOW = "ad_gap_flow"
        const val GAP_STEADY = "ad_gap_steady"
        const val DECLINE_MAX = "ad_decline_max"
        const val COOLDOWN_S = "ad_cooldown_s"
        const val RECAP_EVERY = "recap_every"
        const val INTERSTITIALS_ON = "interstitials_on"

        /** The shipped values, as the Remote Config in-app defaults. */
        fun defaults(d: Tuning = Tuning()): Map<String, Any> = mapOf(
            FIRST_LEVEL to d.firstLevel, GAP_FLOW to d.gapFlow, GAP_STEADY to d.gapSteady, DECLINE_MAX to d.declineMax,
            COOLDOWN_S to d.cooldownMs / 1000, RECAP_EVERY to d.recapEvery, INTERSTITIALS_ON to d.interstitialsOn,
        )

        fun from(int: (String) -> Long, bool: (String) -> Boolean) = Tuning(
            int(FIRST_LEVEL).toInt(), int(GAP_FLOW).toInt(), int(GAP_STEADY).toInt(), int(DECLINE_MAX).toInt(),
            int(COOLDOWN_S) * 1000, int(RECAP_EVERY).toInt(), bool(INTERSTITIALS_ON),
        ).clamped()

        /** Player stage for A/B targeting: tests on ads should only include players who actually see them. */
        fun stage(unlocked: Int, firstLevel: Int) = when {
            unlocked > firstLevel -> "veteran"
            unlocked > 20 -> "mid"
            else -> "new"
        }
    }
}
