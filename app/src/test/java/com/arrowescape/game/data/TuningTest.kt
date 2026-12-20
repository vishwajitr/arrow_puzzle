package com.arrowescape.game.data

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TuningTest {
    @Test fun defaultsAreTheShippedBehaviour() {
        val d = Tuning()
        assertThat(listOf(d.firstLevel, d.gapFlow, d.gapSteady, d.declineMax, d.recapEvery)).containsExactly(50, 2, 3, 2, 3).inOrder()
        assertThat(d.cooldownMs).isEqualTo(30_000L)
        assertThat(d.interstitialsOn).isTrue()
    }

    @Test fun mistypedConsoleValuesAreClamped() {
        val t = Tuning(firstLevel = 0, gapFlow = 0, gapSteady = 999, declineMax = -4, cooldownMs = 1_000L, recapEvery = 1).clamped()
        assertThat(t.firstLevel).isEqualTo(10)
        assertThat(t.gapFlow).isEqualTo(1)
        assertThat(t.gapSteady).isEqualTo(10)
        assertThat(t.declineMax).isEqualTo(0)
        assertThat(t.cooldownMs).isEqualTo(10_000L)
        assertThat(t.recapEvery).isEqualTo(2)
        assertThat(Tuning(recapEvery = 0).clamped().recapEvery).isEqualTo(0) // 0 = recap off
        assertThat(Tuning(recapEvery = -5).clamped().recapEvery).isEqualTo(0)
    }

    @Test fun remoteConfigDefaultsRoundTripToTheSameTuning() {
        val d = Tuning.defaults()
        val t = Tuning.from({ (d[it] as Number).toLong() }, { d[it] as Boolean })
        assertThat(t).isEqualTo(Tuning())
    }

    @Test fun stageSeparatesPlayersWhoSeeAds() {
        assertThat(Tuning.stage(5, 50)).isEqualTo("new")
        assertThat(Tuning.stage(21, 50)).isEqualTo("mid")
        assertThat(Tuning.stage(51, 50)).isEqualTo("veteran")
        assertThat(Tuning.stage(41, 35)).isEqualTo("veteran") // follows the console's first level
    }
}
