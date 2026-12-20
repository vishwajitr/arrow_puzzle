package com.arrowescape.game.game

/** How the player is doing right now: drives ad spacing and the recap message. */
enum class Mood { STRUGGLING, STEADY, FLOW }

data class Result(val level: Int, val stars: Int, val seconds: Int)

/** Shown after every [Performance.RECAP_EVERY] cleared levels. [starsDelta] compares with the 3 levels before (null if none). */
data class Recap(val results: List<Result>, val streak: Int, val starsDelta: Int?, val mood: Mood) {
    val stars get() = results.sumOf { it.stars }
    val avgSeconds get() = results.map { it.seconds }.average().toInt()
    val message get() = when {
        streak >= 2 -> "🔥 $streak perfect levels in a row!"
        starsDelta != null && starsDelta > 0 -> "Up $starsDelta stars on the last 3. Keep it up!"
        mood == Mood.STRUGGLING -> "Tricky stretch. Use a hint if you're stuck."
        mood == Mood.FLOW -> "You're on fire!"
        else -> "Steady progress. Nice work!"
    }
}

/**
 * This session's cleared levels (pure, no Android). Mood: STRUGGLING after a 1-star win or a weak last 3 (under 5 stars of 9),
 * FLOW after two 3-star wins in a row, else STEADY. Skips and replays of the same level aren't recorded.
 */
class Performance {
    private val all = mutableListOf<Result>()

    /** False (and ignored) if [r] repeats the previous level. */
    fun add(r: Result): Boolean {
        if (all.lastOrNull()?.level == r.level) return false
        all += r
        return true
    }

    val mood: Mood get() {
        val last = all.lastOrNull() ?: return Mood.STEADY
        val last3 = all.takeLast(3)
        return when {
            last.stars == 1 || (last3.size == 3 && last3.sumOf { it.stars } < 5) -> Mood.STRUGGLING
            all.takeLast(2).let { it.size == 2 && it.all { r -> r.stars == 3 } } -> Mood.FLOW
            else -> Mood.STEADY
        }
    }

    fun recap(): Recap? {
        if (all.isEmpty() || all.size % RECAP_EVERY != 0) return null
        val now = all.takeLast(RECAP_EVERY)
        val before = all.dropLast(RECAP_EVERY).takeLast(RECAP_EVERY).takeIf { it.size == RECAP_EVERY }
        return Recap(now, all.takeLastWhile { it.stars == 3 }.size, before?.let { now.sumOf { r -> r.stars } - it.sumOf { r -> r.stars } }, mood)
    }

    companion object { const val RECAP_EVERY = 3 }
}
