package com.arrowescape.game.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.mutableStateOf
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Surface
import androidx.compose.ui.platform.LocalContext
import androidx.core.os.bundleOf
import com.arrowescape.game.App
import com.arrowescape.game.data.ShareTarget
import com.arrowescape.game.data.askForReviewOnce
import com.arrowescape.game.data.iqTitle
import com.arrowescape.game.data.shareIq
import com.google.firebase.analytics.FirebaseAnalytics
import com.arrowescape.game.data.AdBanner
import com.google.android.gms.ads.nativead.NativeAd
import androidx.compose.runtime.mutableIntStateOf
import com.arrowescape.game.data.Ads
import com.arrowescape.game.data.Settings
import com.arrowescape.game.game.BoardEvent
import com.arrowescape.game.game.GameViewModel
import com.arrowescape.game.game.Levels
import com.arrowescape.game.game.Recap
import com.arrowescape.game.game.SKIP_COST
import com.arrowescape.game.game.Status
import kotlinx.coroutines.delay
import kotlin.random.Random

@Composable
fun GameScreen(vm: GameViewModel, ads: Ads, settings: Settings, onHome: () -> Unit, removeAdsPrice: String? = null, onRemoveAds: () -> Unit = {}) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val rewardedReady by ads.rewardedReady.collectAsStateWithLifecycle()
    val nativeAd by ads.native.collectAsStateWithLifecycle()
    val adsRemoved by ads.removed.collectAsStateWithLifecycle()
    val intro by ads.intro.collectAsStateWithLifecycle()
    val watchForHint = { ads.showRewarded(vm::rewardHint) }
    val haptics = LocalHapticFeedback.current
    val daily = Levels.isDaily(ui.levelNumber) // a treat: no skip, IQ banner, review prompt or interstitial
    val pictures = Levels.isPictures(ui.levelNumber) // same treat, plus Next is a new random picture with no ad
    val special = daily || pictures
    // Every Nth (Tuning.recapEvery, 3) cleared level of the session shows a performance recap instead of the IQ banner's slot (and that win carries no ad).
    val iqShown = !special && isMilestone(ui.levelNumber)
    val recap = ui.recap.takeIf { !special && !iqShown }
    val look = LocalLook.current

    LaunchedEffect(settings.haptics) {
        if (settings.haptics) vm.events.collect {
            haptics.performHapticFeedback(if (it is BoardEvent.Exit) HapticFeedbackType.ContextClick else HapticFeedbackType.Reject)
        }
    }
    LaunchedEffect(ui.status, settings.haptics) {
        if (ui.status == Status.WON && settings.haptics) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
    }
    // Ask for a Play review once ever, after a win (a happy moment) once the player is invested, never on an IQ milestone.
    val activity = LocalActivity.current
    val app = LocalContext.current.applicationContext as App
    LaunchedEffect(ui.status) {
        if (ui.status == Status.WON && !special && ui.levelNumber >= REVIEW_LEVEL && !isMilestone(ui.levelNumber) && activity != null) {
            delay(1500) // let the stars and confetti play first
            askForReviewOnce(activity, app.prefs)
        }
    }

    // Stall detection: no correct move for STALL_MS (wrong taps don't count) -> pulse the hint, the best moment to offer it.
    // Longer stall (SKIP_STALL_MS, even with a hint shown) -> also offer to skip. Hint first: it's cheaper and keeps the player solving.
    var stuck by remember { mutableStateOf(false) }
    var veryStuck by remember { mutableStateOf(false) }
    LaunchedEffect(ui.level, ui.alive.count { it }, ui.hint, ui.status, ui.paused) {
        stuck = false
        if (ui.status == Status.PLAYING && ui.hint == null && !ui.paused) { delay(STALL_MS); stuck = true }
    }
    LaunchedEffect(ui.level, ui.alive.count { it }, ui.status, ui.paused) {
        veryStuck = false
        if (ui.status == Status.PLAYING && !ui.paused) { delay(SKIP_STALL_MS); veryStuck = true }
    }
    // No skipping the tutorial (it teaches the rules) or a daily challenge; needs an ad or SKIP_COST tokens to pay with.
    val canSkip = !special && ui.levelNumber > Levels.TUTORIAL_LEVELS && (rewardedReady || ui.tokens >= SKIP_COST)
    var skipAsk by remember { mutableStateOf(false) }
    val skipTo = { viaAd: Boolean -> val n = ui.levelNumber; skipAsk = false; vm.skip(viaAd) { vm.load(n + 1) } }
    val pulse = if (stuck) rememberInfiniteTransition(label = "stuck")
        .animateFloat(1f, 1.08f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "pulse").value else 1f

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            // HUD
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RoundIcon("Ⅱ", "Pause") { vm.setPaused(true) }
                Spacer(Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val title = when { daily -> "Daily"; pictures -> "Picture · ${Levels.pictureShape(ui.levelNumber).name.lowercase().replaceFirstChar(Char::uppercase)}"; else -> "Level ${ui.levelNumber}" }
                    if (look.playful) Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    else Text(title.uppercase(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium, letterSpacing = 3.sp)
                    Row(Modifier.semantics { contentDescription = "${ui.hearts} hearts" }) {
                        // Playful: the colour emoji heart. Classic: U+FE0E forces the plain text glyph.
                        val heart = if (look.playful) "\u2665" else "\u2665\uFE0E"
                        repeat(3) { Text(heart, Modifier.padding(horizontal = 2.dp).clearAndSetSemantics {}, color = if (it < ui.hearts) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f), fontSize = if (look.playful) 22.sp else 16.sp) }
                    }
                }
                Spacer(Modifier.weight(1f))
                RoundIcon("↻", "Restart") { vm.restart() }
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 20.dp), contentAlignment = Alignment.Center) {
                ui.level?.let { BoardView(it, ui.alive, ui.hint, vm.events, vm::tap, Modifier.fillMaxSize()) }
            }
            SecondaryButton(vm::hint, Modifier.height(if (look.playful) 52.dp else 48.dp).scale(if (ui.tokens > 0) pulse else 1f), enabled = ui.tokens > 0 && ui.hint == null && ui.status == Status.PLAYING) {
                if (look.playful) Text("Hint  ·  ${ui.tokens}", style = MaterialTheme.typography.titleMedium)
                else Text("Hint   ${ui.tokens}", style = MaterialTheme.typography.labelLarge, letterSpacing = 1.sp)
            }
            if (ui.tokens == 0 && rewardedReady && ui.status == Status.PLAYING && ui.hint == null) TextButton(watchForHint, Modifier.scale(pulse)) {
                Text(if (stuck) "Stuck? Watch an ad for a hint" else "Watch an ad for a hint", letterSpacing = 0.5.sp)
            }
            if (canSkip && veryStuck && ui.status == Status.PLAYING) TextButton({ skipAsk = true }) { Text("Skip this level", letterSpacing = 0.5.sp) }
            Spacer(Modifier.height(16.dp)) // AdMob: keep banners clear of tappable controls
            AdBanner(ads)
        }

        if (ui.status == Status.WON) Confetti(look)
    }

    when {
        intro != null -> RewardedIntroDialog(intro!!)
        skipAsk && canSkip -> AlertDialog(
            onDismissRequest = { skipAsk = false },
            title = { Text("Skip this level?") },
            text = { Text("It counts as cleared with no stars. You can come back for the stars any time.") },
            confirmButton = {
                if (rewardedReady) Button(onClick = { ads.showRewarded { skipTo(true) } }) { Text("Watch ad") }
                else Button(onClick = { skipTo(false) }) { Text("Use $SKIP_COST hints") }
            },
            dismissButton = {
                Row {
                    if (rewardedReady && ui.tokens >= SKIP_COST) TextButton(onClick = { skipTo(false) }) { Text("Use $SKIP_COST hints") }
                    TextButton(onClick = { skipAsk = false }) { Text("Cancel") }
                }
            },
        )
        ui.status == Status.WON -> WinDialog(
            stars = ui.stars,
            iq = ui.iq.takeIf { iqShown },
            recap = recap,
            // Native card: not with the IQ banner (its space) or when a full-screen ad follows (one ad per break).
            nativeAd = nativeAd?.takeIf { !adsRemoved && (special || !isMilestone(ui.levelNumber)) && !ads.interstitialDue(ui.levelNumber, ui.stars, ui.mood, recap != null) },
            onNativeGone = ads::onNativeShown,
            note = when {
                !daily -> null
                ui.dailyReward > 0 -> "Daily done! +${ui.dailyReward} hints"
                else -> "Already done today. New puzzle tomorrow."
            },
            // Home after a win is the same natural break as Next, so it goes through the same pacing.
            onHome = { if (special) onHome() else ads.maybeShowInterstitial(ui.levelNumber, ui.stars, ui.mood, recap != null, onBonus = { vm.rewardTokens(1) }, then = onHome) },
            // An ad is about to show: offer the way out right here, where it's relevant. Hidden for buyers (no ad due).
            removeAdsPrice = removeAdsPrice?.takeIf { !special && ads.interstitialDue(ui.levelNumber, ui.stars, ui.mood, recap != null) },
            onRemoveAds = onRemoveAds,
            // A perfect win is the happiest moment: offer a bigger reward for an optional ad.
            onDoubleReward = if (ui.stars == 3 && rewardedReady) ({ ads.showRewarded { vm.rewardTokens(BONUS_TOKENS) } }) else null,
            onShare = { target ->
                activity?.let { shareIq(it, ui.iq, ui.cleared, target) }
                app.analytics.logEvent(FirebaseAnalytics.Event.SHARE, bundleOf(FirebaseAnalytics.Param.METHOD to target.name.lowercase(), FirebaseAnalytics.Param.CONTENT_TYPE to "puzzle_iq"))
            },
            hasNext = !daily, // levels never run out: clearing 500 opens 501–1000
            onNext = {
                // Capture the level now: reading ui.levelNumber inside the callback after the ad closes picks up any
                // advance a second Next tap already made, which skipped a level.
                val n = ui.levelNumber
                if (pictures) vm.load(Levels.pictures()) else ads.maybeShowInterstitial(n, ui.stars, ui.mood, recap != null, onBonus = { vm.rewardTokens(1) }) { vm.load(n + 1) }
            },
            onReplay = vm::restart,
        )
        ui.status == Status.FAILED -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Out of hearts") },
            text = { Text("Retry the level, or keep going with one heart.") },
            confirmButton = { Button(onClick = vm::restart) { Text("Retry") } },
            dismissButton = {
                FlowRow(horizontalArrangement = Arrangement.End) {
                    if (canSkip) TextButton(onClick = { skipAsk = true }) { Text("Skip") }
                    if (ui.tokens > 0) TextButton(onClick = vm::revive) { Text("Continue (1 hint)") }
                    // Offered even with hints in hand: players who'd rather keep their hints watch instead.
                    if (rewardedReady) TextButton(onClick = { ads.showRewarded(vm::reviveFree) }) { Text("Watch ad: +1 heart") }
                }
            },
        )
        ui.paused -> AlertDialog(
            onDismissRequest = { vm.setPaused(false) },
            title = { Text("Paused") },
            confirmButton = { Button(onClick = { vm.setPaused(false) }) { Text("Resume") } },
            dismissButton = {
                Row {
                    TextButton(onClick = vm::restart) { Text("Restart") }
                    TextButton(onClick = onHome) { Text("Home") }
                }
            },
        )
    }
}

private const val STALL_MS = 20_000L
private const val SKIP_STALL_MS = 60_000L
private const val REVIEW_LEVEL = 15
private const val BONUS_TOKENS = 2

/** Every 10th level (end of the tutorial, then 20, 30, ...) shows the Puzzle IQ banner with share buttons. */
private fun isMilestone(level: Int) = level % 10 == 0

@Composable
private fun RoundIcon(symbol: String, label: String, onClick: () -> Unit) {
    val playful = LocalLook.current.playful
    SecondaryButton(onClick, Modifier.size(if (playful) 52.dp else 48.dp).semantics { contentDescription = label }, contentPadding = PaddingValues(0.dp)) {
        Text(symbol, fontSize = if (playful) 22.sp else 18.sp, fontWeight = if (playful) FontWeight.Bold else null, modifier = Modifier.clearAndSetSemantics {})
    }
}

@Composable
private fun WinDialog(stars: Int, iq: Int?, recap: Recap?, nativeAd: NativeAd?, onNativeGone: (NativeAd) -> Unit, note: String?, onHome: () -> Unit, onShare: (ShareTarget) -> Unit, removeAdsPrice: String?, onRemoveAds: () -> Unit, onDoubleReward: (() -> Unit)?, hasNext: Boolean, onNext: () -> Unit, onReplay: () -> Unit) = AlertDialog(
    onDismissRequest = {},
    title = { Text(if (LocalLook.current.playful) "Cleared!" else "Level cleared", Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontWeight = FontWeight.Medium) },
    text = { Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            repeat(3) { i ->
                val s = remember { Animatable(0f) }
                LaunchedEffect(Unit) {
                    delay(250L + i * 220L)
                    s.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
                }
                Text(
                    "★", fontSize = if (LocalLook.current.playful) 52.sp else 40.sp, modifier = Modifier.padding(horizontal = 4.dp).scale(s.value),
                    color = if (i < stars) LocalLook.current.gold else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f),
                )
            }
        }
        if (note != null) Text(note, Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
        if (iq != null) IqBanner(iq, onShare)
        if (recap != null) RecapCard(recap)
        var claimed by remember { mutableStateOf(false) }
        if (onDoubleReward != null && !claimed) TextButton({ claimed = true; onDoubleReward() }, Modifier.padding(top = 8.dp)) { Text("Perfect! Watch an ad for +$BONUS_TOKENS hints") }
        if (nativeAd != null) NativeAdCard(nativeAd, onNativeGone, Modifier.padding(top = 16.dp, bottom = 8.dp))
        if (removeAdsPrice != null) TextButton(onRemoveAds, Modifier.padding(top = 8.dp)) { Text("Short ad next  ·  Remove ads $removeAdsPrice") }
    } },
    confirmButton = { if (hasNext) Button(onClick = onNext) { Text("Next") } else Button(onClick = onHome) { Text("Home") } },
    dismissButton = { TextButton(onClick = onReplay) { Text("Replay") } },
)

/** Every 3rd level: the player's last 3 results, a streak/trend line, and a motivating message. */
@Composable
private fun RecapCard(r: Recap) {
    val look = LocalLook.current
    Column(
        Modifier.padding(top = 14.dp).fillMaxWidth().background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f), RoundedCornerShape(16.dp)).padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Your last ${r.results.size} levels", fontWeight = FontWeight.Medium)
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.Center) {
            r.results.forEach { res ->
                Column(Modifier.padding(horizontal = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Lv ${res.level}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                    Text("★".repeat(res.stars) + "☆".repeat(3 - res.stars), color = look.gold, fontSize = 18.sp)
                }
            }
        }
        Text("${r.stars} of ${r.results.size * 3} stars  ·  ${r.avgSeconds}s per level", Modifier.padding(top = 6.dp), fontSize = 13.sp)
        Text(r.message, Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    }
}

/** Closed-form particles: position is a function of time only, so the only state is the clock. */
@Composable
private fun Confetti(look: Look) {
    val parts = remember {
        val r = Random(System.nanoTime())
        List(if (look.playful) 120 else 70) { i ->
            floatArrayOf(r.nextFloat(), -0.05f - r.nextFloat() * 0.1f, (r.nextFloat() - 0.5f) * 0.5f, 0.25f + r.nextFloat() * 0.5f, r.nextFloat() * 360f, (r.nextFloat() - 0.5f) * 720f, i.toFloat())
        }
    }
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (time < 3.5f) withFrameNanos { time = (it - start) / 1e9f }
    }
    if (time >= 3.5f) return
    Canvas(Modifier.fillMaxSize()) {
        parts.forEach { (x0, y0, vx, vy, rot0, spin, i) ->
            val x = (x0 + vx * time) * size.width
            val y = (y0 + vy * time + 0.25f * time * time) * size.height
            rotate(rot0 + spin * time, Offset(x, y)) {
                val (w, h) = if (look.playful) 12f to 6f else 14f to 3f
                drawRect(look.confetti[i.toInt() % look.confetti.size].copy(alpha = (1f - time / 3.5f).coerceIn(0f, 1f)), Offset(x - w / 2, y - h / 2), Size(w, h))
            }
        }
    }
}

private operator fun FloatArray.component6() = this[5]
private operator fun FloatArray.component7() = this[6]

/** Milestone reward: the player's Puzzle IQ, with one-tap sharing. */
@Composable
private fun IqBanner(iq: Int, onShare: (ShareTarget) -> Unit) {
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(900); shown.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)) }
    Column(Modifier.padding(top = 16.dp).fillMaxWidth().scale(shown.value), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(color = MaterialTheme.colorScheme.primary, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("YOUR PUZZLE IQ", style = MaterialTheme.typography.labelMedium, letterSpacing = 2.sp)
                Text("$iq", fontSize = 44.sp, fontWeight = FontWeight.Bold)
                Text("★ ${iqTitle(iq)} ★", color = LocalLook.current.gold, fontWeight = FontWeight.Bold)
            }
        }
        Text("Share it", Modifier.padding(top = 10.dp), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
            ShareTarget.entries.forEach { t -> TextButton({ onShare(t) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text(t.label) } }
        }
    }
}

/** AdMob's required opt-out screen before a rewarded interstitial: a countdown the player can cancel. */
@Composable
private fun RewardedIntroDialog(offer: Ads.RewardedIntro) {
    var left by remember(offer) { mutableIntStateOf(INTRO_SECONDS) }
    LaunchedEffect(offer) {
        while (left > 0) { delay(1000); left-- }
        offer.accept()
    }
    AlertDialog(
        onDismissRequest = offer.decline,
        title = { Text("Free hint!") },
        text = { Text("Watch a short video to get 1 hint. Videos can't be skipped. Starting in $left…") },
        confirmButton = { Button(onClick = offer.accept) { Text("Watch now") } },
        dismissButton = { TextButton(onClick = offer.decline) { Text("No thanks") } },
    )
}

private const val INTRO_SECONDS = 5
