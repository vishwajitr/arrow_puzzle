package com.arrowescape.game.game

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PerformanceTest {
    private fun perf(vararg stars: Int) = Performance().also { p -> stars.forEachIndexed { i, s -> p.add(Result(50 + i, s, 20)) } }

    @Test fun moodFollowsRecentResults() {
        assertThat(perf().mood).isEqualTo(Mood.STEADY)
        assertThat(perf(3, 2).mood).isEqualTo(Mood.STEADY)
        assertThat(perf(2, 3, 3).mood).isEqualTo(Mood.FLOW)
        assertThat(perf(3, 3, 1).mood).isEqualTo(Mood.STRUGGLING) // a 1-star win
        assertThat(perf(2, 2, 2).mood).isEqualTo(Mood.STEADY)
        assertThat(perf(1, 2, 2).mood).isEqualTo(Mood.STEADY) // 5 of 9 and the last one was fine
        assertThat(perf(2, 2, 1).mood).isEqualTo(Mood.STRUGGLING)
    }

    @Test fun recapEveryThirdLevelWithStreakAndTrend() {
        assertThat(perf(3, 3).recap()).isNull()
        val first = perf(3, 3, 2).recap()!!
        assertThat(first.stars).isEqualTo(8)
        assertThat(first.starsDelta).isNull() // nothing to compare with yet
        val second = perf(3, 3, 2, 3, 3, 3).recap()!!
        assertThat(second.streak).isEqualTo(3)
        assertThat(second.starsDelta).isEqualTo(1)
        assertThat(second.message).contains("3 perfect")
        assertThat(perf(2, 2, 3, 2, 2, 3).recap()!!.message).contains("Steady") // same stars as before, no streak
        assertThat(perf(3, 3, 2, 2, 2, 3, 3).recap()).isNull() // 7th level
    }

    @Test fun recapIntervalComesFromTheTuning() {
        var every = 3
        val p = Performance { every }
        listOf(3, 3).forEachIndexed { i, st -> p.add(Result(50 + i, st, 20)) }
        every = 2
        assertThat(p.recap()!!.results).hasSize(2)
        every = 0
        assertThat(p.recap()).isNull() // off
        every = 5
        assertThat(p.recap()).isNull()
    }

    @Test fun replayingTheSameLevelIsIgnored() {
        val p = perf(3, 3)
        assertThat(p.add(Result(51, 1, 5))).isFalse()
        assertThat(p.mood).isEqualTo(Mood.FLOW)
        assertThat(p.recap()).isNull()
    }
}
