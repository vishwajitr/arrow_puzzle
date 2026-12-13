package com.arrowescape.game.data

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AdPacerTest {
    private val start = 10 * AdPacer.COOLDOWN_MS // well past the cooldown from time 0

    @Test fun earlyLevelsAndReplaysNeverShowAds() {
        val p = AdPacer()
        repeat(10) { assertThat(p.onNext(5, 3, start + it * AdPacer.COOLDOWN_MS)).isFalse() }
    }

    @Test fun threeCalmWinsShowOneAd() {
        val p = AdPacer()
        assertThat(p.onNext(21, 3, start)).isFalse() // first level of the session, 1 since ad
        assertThat(p.onNext(22, 3, start)).isFalse() // 2 since ad
        assertThat(p.onNext(23, 3, start)).isTrue()
        p.onFullScreen(start)
        assertThat(p.onNext(24, 3, start + AdPacer.COOLDOWN_MS)).isFalse() // counter reset
    }

    @Test fun struggleDelaysTheAdToTheNextCalmWin() {
        val p = AdPacer()
        p.onNext(21, 3, start); p.onNext(22, 3, start)
        assertThat(p.onNext(23, 1, start)).isFalse()
        assertThat(p.onNext(24, 2, start)).isTrue()
    }

    @Test fun cooldownBlocksEvenWhenEnoughLevels() {
        val p = AdPacer()
        p.onNext(21, 3, start); p.onNext(22, 3, start)
        p.onRewarded(start)
        p.onNext(23, 3, start); p.onNext(24, 3, start)
        assertThat(p.onNext(25, 3, start + AdPacer.COOLDOWN_MS - 1)).isFalse()
        assertThat(p.onNext(26, 3, start + AdPacer.COOLDOWN_MS)).isTrue()
    }

    @Test fun rewardedResetsTheCounter() {
        val p = AdPacer()
        p.onNext(21, 3, start); p.onNext(22, 3, start)
        p.onRewarded(start)
        val later = start + AdPacer.COOLDOWN_MS
        assertThat(p.onNext(23, 3, later)).isFalse()
        assertThat(p.onNext(24, 3, later)).isFalse()
        assertThat(p.onNext(25, 3, later)).isTrue()
    }

    @Test fun dueMatchesWhatNextWillDo() {
        val p = AdPacer()
        p.onNext(21, 3, start); p.onNext(22, 3, start)
        assertThat(p.interstitialDue(23, 3, start)).isTrue()
        assertThat(p.interstitialDue(23, 1, start)).isFalse()
    }

    @Test fun appOpenOnlyForRegularsAndEveryFourHours() {
        val p = AdPacer()
        assertThat(p.appOpenDue(veteran = false, start)).isFalse()
        assertThat(p.appOpenDue(veteran = true, start + AdPacer.APP_OPEN_GAP_MS)).isTrue()
        p.onAppOpen(start + AdPacer.APP_OPEN_GAP_MS)
        assertThat(p.appOpenDue(true, start + AdPacer.APP_OPEN_GAP_MS + 3_600_000L)).isFalse()
        assertThat(p.appOpenDue(true, start + 2 * AdPacer.APP_OPEN_GAP_MS)).isTrue()
    }
}
