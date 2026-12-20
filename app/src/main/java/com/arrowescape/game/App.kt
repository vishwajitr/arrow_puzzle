package com.arrowescape.game

import android.app.Application
import com.arrowescape.game.data.Prefs
import com.arrowescape.game.data.Tuning
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.remoteConfigSettings
import com.google.firebase.analytics.FirebaseAnalytics
import com.arrowescape.game.data.Sfx

/** Manual DI: the whole object graph is these singletons. */
class App : Application() {
    val prefs by lazy { Prefs(this) }
    val sfx by lazy { Sfx(this) }
    /** This session's results: feeds the 3-level recap and the ad pacing mood. Resets when the process dies. */
    val performance = com.arrowescape.game.game.Performance { tuning.recapEvery }
    /** Current knobs. Values fetched this session apply from the next launch, so a session never changes rules midway. */
    @Volatile var tuning = Tuning()
        private set
    private var stage: String? = null

    override fun onCreate() {
        super.onCreate()
        val rc = FirebaseRemoteConfig.getInstance()
        rc.setConfigSettingsAsync(remoteConfigSettings { minimumFetchIntervalInSeconds = if (BuildConfig.DEBUG) 0 else 12 * 3600L })
        rc.setDefaultsAsync(Tuning.defaults()).addOnCompleteListener {
            rc.activate().addOnCompleteListener { // adopt what the last launch fetched, then fetch for the next one
                tuning = Tuning.from({ rc.getLong(it) }, { rc.getBoolean(it) })
                rc.fetch()
            }
        }
    }

    /** Sets the Firebase user property `stage` (new / mid / veteran) so A/B tests can target who sees the change. */
    fun updateStage(unlocked: Int) {
        val s = Tuning.stage(unlocked, tuning.firstLevel)
        if (s != stage) { stage = s; analytics.setUserProperty("stage", s) }
    }
    /** Firebase logs retention, ad_impression (from AdMob) and in_app_purchase (from Play) by itself; level events are ours. */
    val analytics by lazy { FirebaseAnalytics.getInstance(this) }
}
