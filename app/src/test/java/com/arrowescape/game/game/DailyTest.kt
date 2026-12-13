package com.arrowescape.game.game

import com.arrowescape.game.data.Progress
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DailyTest {
    private fun load(day: Long) = Levels.load(Levels.daily(day)) { error("daily levels are generated, not read from assets") }

    @Test fun sameDaySameLevelNextDayDifferent() {
        assertThat(load(20_440)).isEqualTo(load(20_440))
        assertThat(load(20_441)).isNotEqualTo(load(20_440))
    }

    @Test fun dailyLevelsAreSolvable() {
        (20_440L until 20_450L).forEach { assertThat(Solver.solve(load(it))).isNotNull() }
    }

    @Test fun dailyNumbersNeverCountAsLevels() {
        assertThat(Levels.isDaily(Levels.daily(20_440))).isTrue()
        assertThat(Levels.isDaily(Levels.TOTAL)).isFalse()
        // Daily wins are stored apart from stars, so the next level to play stays the same.
        assertThat(Progress(stars = mapOf(1 to 3, 2 to 2), dailyDone = 20_440, dailyStreak = 5).unlocked).isEqualTo(3)
    }
}
