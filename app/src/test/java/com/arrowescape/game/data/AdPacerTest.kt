package com.arrowescape.game.data

import com.arrowescape.game.game.Mood
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AdPacerTest {
    private val start = 10 * Tuning().cooldownMs // well past the cooldown from time 0
    private val lv = Tuning().firstLevel

    /** Plays [n] calm wins from [lv], showing an ad whenever due; returns the levels that showed one. */
    private fun play(p: AdPacer, n: Int, mood: Mood): List<Int> {
        var t = start
        return (lv until lv + n).filter { l ->
            p.onNext(l, 3, t, mood).also { if (it) p.onFullScreen(t); t += Tuning().cooldownMs }
        }
    }

    @Test fun earlyLevelsNeverShowAds() {
        val p = AdPacer()
        repeat(10) { assertThat(p.onNext(lv - 1, 3, start + it * Tuning().cooldownMs, Mood.FLOW)).isFalse() }
    }

    @Test fun flowGetsAnAdEverySecondLevel() = assertThat(play(AdPacer(), 6, Mood.FLOW)).containsExactly(lv + 1, lv + 3, lv + 5).inOrder()

    @Test fun steadyGetsAnAdEveryThirdLevel() = assertThat(play(AdPacer(), 6, Mood.STEADY)).containsExactly(lv + 2, lv + 5).inOrder()

    @Test fun strugglingNeverGetsAnAdButItIsOwedAtTheNextCalmWin() {
        val p = AdPacer()
        repeat(5) { assertThat(p.onNext(lv + it, 3, start + it * Tuning().cooldownMs, Mood.STRUGGLING)).isFalse() }
        assertThat(p.onNext(lv + 5, 3, start + 9 * Tuning().cooldownMs, Mood.STEADY)).isTrue()
    }

    @Test fun recapLevelCarriesNoAdSoItMovesToTheNext() {
        val p = AdPacer()
        p.onNext(lv, 3, start, Mood.FLOW)
        assertThat(p.onNext(lv + 1, 3, start, Mood.FLOW, quiet = true)).isFalse()
        assertThat(p.onNext(lv + 2, 3, start, Mood.FLOW)).isTrue()
    }

    @Test fun declinesStretchTheGapAndAcceptingResetsIt() {
        val p = AdPacer()
        assertThat(p.gap(Mood.FLOW)).isEqualTo(2)
        p.onDeclined(); p.onDeclined(); p.onDeclined()
        assertThat(p.gap(Mood.FLOW)).isEqualTo(4) // capped at +2
        assertThat(p.gap(Mood.STEADY)).isEqualTo(5)
        p.onAccepted()
        assertThat(p.gap(Mood.FLOW)).isEqualTo(2)
    }

    @Test fun cooldownBlocksEvenWhenEnoughLevels() {
        val p = AdPacer()
        p.onNext(lv, 3, start, Mood.FLOW)
        p.onFullScreen(start)
        assertThat(p.onNext(lv + 1, 3, start + 1, Mood.FLOW)).isFalse()
        assertThat(p.onNext(lv + 2, 3, start + Tuning().cooldownMs, Mood.FLOW)).isTrue()
    }

    @Test fun rewardedStartsTheCooldownAndResetsTheCount() {
        val p = AdPacer()
        p.onRewarded(start)
        assertThat(p.onNext(lv, 3, start + Tuning().cooldownMs, Mood.FLOW)).isFalse()
        assertThat(p.onNext(lv + 1, 3, start + 2 * Tuning().cooldownMs, Mood.FLOW)).isTrue()
    }

    @Test fun dueMatchesWhatNextWillDo() {
        val p = AdPacer()
        p.onNext(lv, 3, start, Mood.FLOW)
        assertThat(p.interstitialDue(lv + 1, 3, start, Mood.FLOW)).isTrue()
        assertThat(p.interstitialDue(lv + 1, 1, start, Mood.FLOW)).isFalse()
        assertThat(p.interstitialDue(lv + 1, 3, start, Mood.STRUGGLING)).isFalse()
        assertThat(p.interstitialDue(lv + 1, 3, start, Mood.FLOW, quiet = true)).isFalse()
    }

    @Test fun appOpenOnlyForRegularsAndEveryFourHours() {
        val p = AdPacer()
        assertThat(p.appOpenDue(veteran = false, start)).isFalse()
        assertThat(p.appOpenDue(veteran = true, start + AdPacer.APP_OPEN_GAP_MS)).isTrue()
        p.onAppOpen(start + AdPacer.APP_OPEN_GAP_MS)
        assertThat(p.appOpenDue(true, start + AdPacer.APP_OPEN_GAP_MS + 3_600_000L)).isFalse()
        assertThat(p.appOpenDue(true, start + 2 * AdPacer.APP_OPEN_GAP_MS)).isTrue()
    }

    @Test fun consoleValuesChangeTheRules() {
        val p = AdPacer { Tuning(firstLevel = 35, gapFlow = 4, gapSteady = 5) }
        assertThat(p.gap(Mood.FLOW)).isEqualTo(4)
        assertThat(p.gap(Mood.STEADY)).isEqualTo(5)
        assertThat(p.onNext(34, 3, start, Mood.FLOW)).isFalse() // before the new first level
        assertThat(p.onNext(35, 3, start, Mood.FLOW)).isFalse()
        assertThat(p.onNext(36, 3, start, Mood.FLOW)).isFalse() // 3rd level since the start, gap is 4
        assertThat(p.onNext(37, 3, start, Mood.FLOW)).isTrue()
    }

    @Test fun valuesAreReadLiveSoAFetchedChangeNeedsNoNewPacer() {
        var t = Tuning()
        val p = AdPacer { t }
        assertThat(p.gap(Mood.STEADY)).isEqualTo(3)
        t = Tuning(gapSteady = 6)
        assertThat(p.gap(Mood.STEADY)).isEqualTo(6)
    }

    @Test fun killSwitchStopsInterstitialsAndAppOpen() {
        val p = AdPacer { Tuning(interstitialsOn = false) }
        assertThat(p.onNext(lv + 10, 3, start, Mood.FLOW)).isFalse()
        assertThat(p.appOpenDue(true, start + AdPacer.APP_OPEN_GAP_MS)).isFalse()
    }
}
