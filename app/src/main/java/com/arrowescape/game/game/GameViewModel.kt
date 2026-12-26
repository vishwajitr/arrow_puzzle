package com.arrowescape.game.game

import android.app.Application
import androidx.core.os.bundleOf
import com.google.firebase.analytics.FirebaseAnalytics
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.arrowescape.game.App
import com.arrowescape.game.data.Sound
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Status { LOADING, PLAYING, WON, FAILED }

data class GameUi(
    val levelNumber: Int,
    val level: Level? = null,
    val alive: List<Boolean> = emptyList(),
    val hearts: Int = Game.MAX_HEARTS,
    val stars: Int = 0,
    val status: Status = Status.LOADING,
    val hint: Int? = null,
    val tokens: Int = 0,
    val paused: Boolean = false,
    val iq: Int = 80,
    /** Hints earned by today's first daily-challenge clear, shown in the win dialog. */
    val dailyReward: Int = 0,
    val cleared: Int = 0,
    val mood: Mood = Mood.STEADY,
    /** Set on every 3rd cleared level of the session (main levels only). */
    val recap: Recap? = null,
)

/** One-shot animation triggers for the board. */
sealed interface BoardEvent {
    data class Exit(val arrow: Int) : BoardEvent
    data class Bounce(val arrow: Int, val distance: Int) : BoardEvent
}

/** Skip costs twice a hint, so a hint stays the cheaper way through; the ad is free. */
const val SKIP_COST = 2

class GameViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = (app as App).prefs
    private val sfx = (app as App).sfx
    private val analytics = (app as App).analytics
    private val performance = (app as App).performance
    private var startedAt = android.os.SystemClock.elapsedRealtime()

    private fun log(event: String, vararg params: Pair<String, Any>) {
        val n = _ui.value.levelNumber
        analytics.logEvent(event, bundleOf(FirebaseAnalytics.Param.LEVEL_NAME to "$n", FirebaseAnalytics.Param.LEVEL to n.toLong(), *params))
    }
    private var game: Game? = null

    private val _ui = MutableStateFlow(GameUi(levelNumber = 1))
    val ui = _ui.asStateFlow()
    private val _events = MutableSharedFlow<BoardEvent>(extraBufferCapacity = 16)
    val events = _events.asSharedFlow()

    init {
        viewModelScope.launch { prefs.progress.collect { p -> _ui.update { it.copy(tokens = p.hintTokens, iq = p.iq, cleared = p.stars.size) } } }
        viewModelScope.launch { prefs.settings.collect { sfx.enabled = it.sound } }
    }

    fun load(n: Int) {
        if (_ui.value.levelNumber == n && game != null) return
        _ui.update { GameUi(levelNumber = n, tokens = it.tokens, iq = it.iq, cleared = it.cleared) }
        viewModelScope.launch {
            val assets = getApplication<Application>().assets
            val level = withContext(Dispatchers.Default) {
                Levels.load(n) { path -> assets.open(path).bufferedReader().use { it.readText() } }
            }
            game = Game(level)
            startedAt = android.os.SystemClock.elapsedRealtime()
            publish()
            log(FirebaseAnalytics.Event.LEVEL_START)
        }
    }

    fun restart() {
        val g = game ?: return
        game = Game(g.level)
        startedAt = android.os.SystemClock.elapsedRealtime()
        _ui.update { it.copy(paused = false) }
        publish()
        log(FirebaseAnalytics.Event.LEVEL_START)
    }

    fun setPaused(p: Boolean) = _ui.update { it.copy(paused = p) }

    fun tap(arrow: Int) {
        val g = game ?: return
        if (_ui.value.paused) return
        when (val r = g.tap(arrow)) {
            is TapResult.Exited -> {
                sfx.play(Sound.EXIT)
                _events.tryEmit(BoardEvent.Exit(r.arrow))
                if (g.won) {
                    sfx.play(Sound.WIN)
                    log(FirebaseAnalytics.Event.LEVEL_END, FirebaseAnalytics.Param.SUCCESS to "true", "stars" to g.stars.toLong(), "mistakes" to g.mistakes.toLong())
                    val n = _ui.value.levelNumber
                    if (!Levels.isDaily(n) && !Levels.isPictures(n)) {
                        val secs = ((android.os.SystemClock.elapsedRealtime() - startedAt) / 1000).toInt().coerceIn(1, 300)
                        val recap = if (performance.add(Result(n, g.stars, secs))) performance.recap() else null
                        _ui.update { it.copy(mood = performance.mood, recap = recap) }
                        if (recap != null) log("recap_shown", "stars" to recap.stars.toLong(), "mood" to recap.mood.name, "streak" to recap.streak.toLong())
                    }
                    viewModelScope.launch {
                        if (Levels.isPictures(n)) Unit // just for fun: no stars, nothing unlocked
                        else if (Levels.isDaily(n)) {
                            val reward = prefs.recordDaily((n - Levels.DAILY_BASE).toLong())
                            _ui.update { it.copy(dailyReward = reward) }
                            if (reward > 0) log("daily_complete", "reward" to reward.toLong())
                        } else prefs.recordWin(n, g.stars)
                    }
                }
            }
            is TapResult.Blocked -> {
                sfx.play(Sound.BLOCK)
                _events.tryEmit(BoardEvent.Bounce(r.arrow, r.distance))
                if (g.failed) log(FirebaseAnalytics.Event.LEVEL_END, FirebaseAnalytics.Param.SUCCESS to "false")
            }
            TapResult.Ignored -> return
        }
        publish(keepHint = _ui.value.hint?.takeIf { g.board.alive[it] })
    }

    /** Spends a token to highlight a removable arrow. */
    fun hint() {
        val g = game ?: return
        if (_ui.value.hint != null || g.won) return
        viewModelScope.launch {
            if (prefs.spendToken()) { _ui.update { it.copy(hint = g.hint()) }; log("hint_used", "source" to "token") }
        }
    }

    /** Reward for a rewarded ad watched for a hint: grants the token and spends it on the hint right away. */
    fun rewardHint() {
        val g = game ?: return
        viewModelScope.launch {
            prefs.addToken()
            if (_ui.value.hint == null && !g.won && prefs.spendToken()) { _ui.update { it.copy(hint = g.hint()) }; log("hint_used", "source" to "ad") }
        }
    }

    /** Reward for an optional rewarded ad (e.g. doubling a 3-star win): [n] hint tokens. */
    fun rewardTokens(n: Int) = viewModelScope.launch { prefs.addToken(n); log("reward_hints", "count" to n.toLong()) }

    /** Spends a token to continue after running out of hearts. */
    fun revive() {
        val g = game ?: return
        viewModelScope.launch {
            if (prefs.spendToken()) { g.revive(); publish(); log("revive", "source" to "token") }
        }
    }

    /** Skips the level: it counts as cleared with 0 stars (replay it for stars). Costs [SKIP_COST] tokens unless paid by an ad. */
    fun skip(viaAd: Boolean, then: () -> Unit) {
        val n = _ui.value.levelNumber
        viewModelScope.launch {
            if (!viaAd && !prefs.spendToken(SKIP_COST)) return@launch
            prefs.recordWin(n, 0)
            log("level_skip", "source" to if (viaAd) "ad" else "token")
            then()
        }
    }

    /** Reward for watching a rewarded ad when out of hearts: one heart back, no token spent. */
    fun reviveFree() { game?.let { it.revive(); publish(); log("revive", "source" to "ad") } }

    private fun publish(keepHint: Int? = null) {
        val g = game ?: return
        _ui.update {
            it.copy(
                level = g.level,
                alive = g.board.alive.toList(),
                hearts = g.hearts,
                stars = g.stars,
                status = when { g.won -> Status.WON; g.failed -> Status.FAILED; else -> Status.PLAYING },
                hint = keepHint,
            )
        }
    }
}
