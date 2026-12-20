package com.arrowescape.game.data

import android.app.Activity
import android.os.Bundle
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.os.bundleOf
import com.arrowescape.game.App
import com.arrowescape.game.BuildConfig
import com.arrowescape.game.game.Mood
import com.google.ads.mediation.admob.AdMobAdapter
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdOptions
import com.google.android.gms.ads.rewardedinterstitial.RewardedInterstitialAd
import com.google.android.gms.ads.rewardedinterstitial.RewardedInterstitialAdLoadCallback
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration
import com.google.android.gms.ads.appopen.AppOpenAd
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.concurrent.thread

/**
 * AdMob behind Google's consent form (UMP): the SDK is only initialised, and ads only requested, once consent allows it.
 * Banner under the board; interstitial between levels; rewarded for a hint; app-open when returning to the app.
 * Debug builds always use Google's test unit ids (see app/build.gradle.kts).
 */
class Ads(private val activity: Activity) {
    private val consent = UserMessagingPlatform.getConsentInformation(activity)
    private var initialising = false

    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready

    private val _privacyOptions = MutableStateFlow(false)
    /** True when the user's region requires an "Ad privacy settings" entry point. */
    val privacyOptionsRequired: StateFlow<Boolean> = _privacyOptions

    /** Set from the "Remove ads" entitlement: hides the banner, interstitials and app-open ads. Rewarded stays (opt-in). */
    val removed = MutableStateFlow(false)

    private val _rewardedReady = MutableStateFlow(false)
    val rewardedReady: StateFlow<Boolean> = _rewardedReady

    /** True while any full-screen ad covers the app, so returning from it doesn't trigger an app-open ad. */
    private var fullScreen = false

    fun start() {
        consent.requestConsentInfoUpdate(
            activity, ConsentRequestParameters.Builder().build(),
            { UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { refresh() } },
            { refresh() },
        )
        refresh() // consent from an earlier session may already allow ads
    }

    fun showPrivacyOptions() = UserMessagingPlatform.showPrivacyOptionsForm(activity) { refresh() }

    private fun refresh() {
        _privacyOptions.value = consent.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
        if (!consent.canRequestAds() || initialising) return
        initialising = true
        MobileAds.setRequestConfiguration(RequestConfiguration.Builder().setMaxAdContentRating(RequestConfiguration.MAX_AD_CONTENT_RATING_PG).build())
        // Google's test app id carries dummy mediation configs whose adapters time out (~30 s); debug skips them.
        if (BuildConfig.DEBUG) MobileAds.disableMediationAdapterInitialization(activity)
        thread { // the SDK asks to be initialised off the main thread
            MobileAds.initialize(activity) {
                activity.runOnUiThread { _ready.value = true; loadInterstitial(); loadRewarded(); loadAppOpen(); loadRewardedInterstitial(); loadNative() }
            }
        }
    }

    private fun callback(reload: () -> Unit, then: () -> Unit = {}) = object : FullScreenContentCallback() {
        override fun onAdDismissedFullScreenContent() { fullScreen = false; reload(); then() }
        override fun onAdFailedToShowFullScreenContent(e: AdError) { fullScreen = false; reload(); then() }
    }

    // --- Interstitial: between levels -------------------------------------------------------------------------------

    private var interstitial: InterstitialAd? = null
    private val app = activity.application as App
    private val pacer = AdPacer { app.tuning }

    /** Set from progress: past the ad-free start, so app-open ads may show. */
    var veteran = false

    private fun loadInterstitial() = InterstitialAd.load(activity, BuildConfig.ADMOB_INTERSTITIAL_ID, AdRequest.Builder().build(),
        object : InterstitialAdLoadCallback() {
            override fun onAdLoaded(ad: InterstitialAd) { interstitial = ad }
            override fun onAdFailedToLoad(e: LoadAdError) { interstitial = null }
        })

    /** True if tapping Next now would show an ad (for the "No ads" nudge, and to keep the native card off that dialog). */
    fun interstitialDue(clearedLevel: Int, stars: Int, mood: Mood, quiet: Boolean) =
        !removed.value && (interstitial != null || rewardedInterstitial != null) &&
            pacer.interstitialDue(clearedLevel, stars, System.currentTimeMillis(), mood, quiet)

    /**
     * On Next: when [AdPacer] says an ad is due, every second due slot offers a rewarded interstitial (via [intro], which
     * the screen shows as an opt-out countdown; watching gives [onBonus]); the others show a plain interstitial. Then [then].
     */
    fun maybeShowInterstitial(clearedLevel: Int, stars: Int, mood: Mood, quiet: Boolean, onBonus: () -> Unit, then: () -> Unit) {
        val now = System.currentTimeMillis()
        val due = pacer.onNext(clearedLevel, stars, now, mood, quiet) && !removed.value
        // Pacing data for tuning in Firebase: how often each mood is eligible, and how often we actually show.
        app.analytics.logEvent("ad_slot", bundleOf("mood" to mood.name, "due" to (if (due) 1L else 0L), "level" to clearedLevel.toLong(), "gap" to pacer.gap(mood).toLong()))
        if (!due) return then()
        val bonus = rewardedInterstitial
        if (++dueSlots % 2 == 0 && bonus != null) {
            pacer.onFullScreen(now) // the slot is used whether or not they accept, so "No thanks" isn't followed by an ad
            _intro.value = RewardedIntro(
                accept = {
                    pacer.onAccepted()
                    _intro.value = null
                    rewardedInterstitial = null
                    fullScreen = true
                    bonus.fullScreenContentCallback = callback(::loadRewardedInterstitial, then)
                    bonus.show(activity) { onBonus() }
                },
                decline = { pacer.onDeclined(); _intro.value = null; then() }, // the ad stays loaded for the next slot
            )
            return
        }
        val ad = interstitial ?: return then()
        interstitial = null
        pacer.onFullScreen(now)
        fullScreen = true
        ad.fullScreenContentCallback = callback(::loadInterstitial, then)
        ad.show(activity)
    }

    // --- Rewarded interstitial: between levels, opt-out intro first (AdMob policy) ------------------------------------

    /** The opt-out offer the game screen must show before a rewarded interstitial. */
    class RewardedIntro(val accept: () -> Unit, val decline: () -> Unit)

    private var rewardedInterstitial: RewardedInterstitialAd? = null
    private var dueSlots = 0
    private val _intro = MutableStateFlow<RewardedIntro?>(null)
    val intro: StateFlow<RewardedIntro?> = _intro

    private fun loadRewardedInterstitial() {
        if (BuildConfig.ADMOB_REWARDED_INTERSTITIAL_ID.isEmpty()) return // no real unit id in this release yet
        RewardedInterstitialAd.load(activity, BuildConfig.ADMOB_REWARDED_INTERSTITIAL_ID, AdRequest.Builder().build(),
            object : RewardedInterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedInterstitialAd) { rewardedInterstitial = ad }
                override fun onAdFailedToLoad(e: LoadAdError) { rewardedInterstitial = null }
            })
    }

    // --- Native: a card in the win dialog -------------------------------------------------------------------------

    private val _native = MutableStateFlow<NativeAd?>(null)
    /** A loaded native ad for the win dialog, or null. Call [onNativeShown] when the dialog that showed it closes. */
    val native: StateFlow<NativeAd?> = _native

    private fun loadNative() {
        if (BuildConfig.ADMOB_NATIVE_ID.isEmpty()) return
        AdLoader.Builder(activity, BuildConfig.ADMOB_NATIVE_ID)
            .forNativeAd { ad -> if (activity.isDestroyed) ad.destroy() else _native.value = ad }
            .withNativeAdOptions(NativeAdOptions.Builder().setAdChoicesPlacement(NativeAdOptions.ADCHOICES_TOP_RIGHT).build())
            .build().loadAd(AdRequest.Builder().build())
    }

    /** [ad]'s card left the screen: free it and, if it was the current one, load a fresh ad for the next win. */
    fun onNativeShown(ad: NativeAd) {
        if (_native.value === ad) { _native.value = null; loadNative() }
        ad.destroy()
    }

    // --- Rewarded: watch an ad for one hint token -------------------------------------------------------------------

    private var rewarded: RewardedAd? = null

    private fun loadRewarded() = RewardedAd.load(activity, BuildConfig.ADMOB_REWARDED_ID, AdRequest.Builder().build(),
        object : RewardedAdLoadCallback() {
            override fun onAdLoaded(ad: RewardedAd) { rewarded = ad; _rewardedReady.value = true }
            override fun onAdFailedToLoad(e: LoadAdError) { rewarded = null; _rewardedReady.value = false }
        })

    /** [onReward] runs only if the user watched long enough to earn it. */
    fun showRewarded(onReward: () -> Unit) {
        val ad = rewarded ?: return
        rewarded = null
        _rewardedReady.value = false
        fullScreen = true
        ad.fullScreenContentCallback = callback(::loadRewarded)
        ad.show(activity) { pacer.onRewarded(System.currentTimeMillis()); onReward() }
    }

    // --- App open: when the user comes back to the app --------------------------------------------------------------

    private var appOpen: AppOpenAd? = null
    private var appOpenLoadedAt = 0L

    private fun loadAppOpen() = AppOpenAd.load(activity, BuildConfig.ADMOB_APP_OPEN_ID, AdRequest.Builder().build(),
        object : AppOpenAd.AppOpenAdLoadCallback() {
            override fun onAdLoaded(ad: AppOpenAd) { appOpen = ad; appOpenLoadedAt = System.currentTimeMillis() }
            override fun onAdFailedToLoad(e: LoadAdError) { appOpen = null }
        })

    /** Call from Activity.onStart on a warm return. Skipped right after another full-screen ad or within the cooldown. */
    fun onAppForegrounded() {
        if (fullScreen || removed.value) return
        val ad = appOpen ?: return
        val now = System.currentTimeMillis()
        if (now - appOpenLoadedAt > APP_OPEN_TTL_MS) { appOpen = null; loadAppOpen(); return } // Google: stale after 4h
        if (!pacer.appOpenDue(veteran, now)) return
        appOpen = null
        pacer.onAppOpen(now)
        fullScreen = true
        ad.fullScreenContentCallback = callback(::loadAppOpen)
        ad.show(activity)
    }

    private companion object {
        const val APP_OPEN_TTL_MS = 4 * 3_600_000L
    }
}

/**
 * Anchored adaptive banner. [collapsible] opens it larger first, then the player collapses it to the strip; AdMob allows
 * that only on static screens (Home), never on the puzzle screen, where accidental taps count as invalid clicks.
 * Draws nothing until ads are allowed, or once ads are removed.
 */
@Composable
fun AdBanner(ads: Ads, modifier: Modifier = Modifier, collapsible: Boolean = false) {
    val ready by ads.ready.collectAsStateWithLifecycle()
    val removed by ads.removed.collectAsStateWithLifecycle()
    if (!ready || removed) return
    val context = LocalContext.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        @Suppress("DEPRECATION") // still the standard-height anchored banner; the "large" replacement is much taller
        val size = remember(maxWidth) { AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, maxWidth.value.toInt()) }
        val view = remember(size) {
            AdView(context).apply { setAdSize(size); adUnitId = BuildConfig.ADMOB_BANNER_ID
                val request = AdRequest.Builder()
                if (collapsible) request.addNetworkExtrasBundle(AdMobAdapter::class.java, Bundle().apply { putString("collapsible", "bottom") })
                loadAd(request.build())
            }
        }
        DisposableEffect(view) { onDispose { view.destroy() } }
        AndroidView({ view }, Modifier.fillMaxWidth().height(size.height.dp))
    }
}
