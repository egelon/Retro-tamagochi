package com.egelon.digitalpet.shared.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.egelon.digitalpet.core.catalog.GameInput
import com.egelon.digitalpet.core.catalog.MiniGame
import com.egelon.digitalpet.core.model.Action
import com.egelon.digitalpet.core.model.ActivePeriod
import com.egelon.digitalpet.core.model.DayKind
import com.egelon.digitalpet.core.model.Now
import com.egelon.digitalpet.core.model.Stage
import com.egelon.digitalpet.shared.AppGraph
import com.egelon.digitalpet.shared.AppPreferences
import com.egelon.digitalpet.shared.GameContent
import com.egelon.digitalpet.shared.PetSnapshot
import com.egelon.digitalpet.shared.appGraph
import com.egelon.digitalpet.shared.reaction.ScenePlay
import com.egelon.digitalpet.shared.sync.SyncNotice
import com.egelon.digitalpet.shared.ui.game.GamePlay
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext

enum class PetPhase { WELCOME, NO_PET, DEAD, PAUSED, LIVING }

data class PetUi(
    val game: GameContent,
    val snapshot: PetSnapshot,
    val preferences: AppPreferences,
    val soundOn: Boolean,
    val notice: SyncNotice?,
    val canCall: Boolean,
) {
    val phase: PetPhase
        get() = when {
            !preferences.welcomed || !canCall && !preferences.callsDeclined -> PetPhase.WELCOME
            snapshot.pet == null -> PetPhase.NO_PET
            snapshot.pet?.stage == Stage.DEAD -> PetPhase.DEAD
            snapshot.pet?.isPaused == true -> PetPhase.PAUSED
            else -> PetPhase.LIVING
        }
}

data class Playing(val number: Int, val play: ScenePlay)

class PetViewModel(private val graph: AppGraph) : ViewModel() {
    val isWatch: Boolean get() = graph.profile.isWatch

    val ui: StateFlow<PetUi?> = combine(
        graph.content, graph.repository.snapshot, graph.preferences, graph.sync.notice,
    ) { game, snapshot, preferences, notice ->
        if (game == null || snapshot == null || preferences == null) return@combine null
        PetUi(game, snapshot, preferences, graph.soundOn(preferences), notice, graph.canCall)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val queue = MutableStateFlow<List<Playing>>(emptyList())
    val scenes: StateFlow<List<Playing>> = queue
    private var sceneCount = 0

    var gamePlay by mutableStateOf<GamePlay?>(null)
        private set

    init {
        viewModelScope.launch {
            graph.reactions.scenes.collect { batch ->
                val added = batch.plays.map { Playing(++sceneCount, it) }
                queue.update { waiting -> if (batch.interrupts) added else waiting + added }
            }
        }
        viewModelScope.launch {
            graph.repository.refresh()
            graph.sync.pull()
        }
    }

    suspend fun watchTheClock() {
        while (coroutineContext.isActive) {
            graph.repository.refresh()
            delay(graph.clock.untilNextMinute().coerceAtLeast(SHORTEST_TICK_MS) + PAST_THE_MINUTE_MS)
        }
    }

    fun refresh() {
        viewModelScope.launch { graph.repository.refresh() }
    }

    fun now(): Now = graph.clock.now()

    fun care(activityId: String) = submit(Action.Do(activityId, newId()))

    fun newEgg(rulesetId: String, name: String) = submit(Action.NewEgg(name, newId(), rulesetId))

    fun pause() = submit(Action.Pause(newId()))

    fun resume() = submit(Action.Resume(newId()))

    fun setActivePeriod(days: DayKind, period: ActivePeriod) = submit(Action.SetActivePeriod(days, period, newId()))

    fun greet() {
        val species = graph.repository.snapshot.value?.pet?.species ?: return
        viewModelScope.launch { graph.reactions.play(GREETING, species) }
    }

    fun play(gameId: String, onReady: () -> Unit) {
        viewModelScope.launch {
            val step = graph.repository.submit(Action.StartGame(gameId, newId())) ?: return@launch
            if (step.refusal != null) return@launch
            gamePlay = GamePlay(gameId, graph.content().simulation.startGame(gameId, step.state))
            onReady()
        }
    }

    fun input(input: GameInput) {
        gamePlay?.input(input)
    }

    suspend fun runGame() {
        val playing = gamePlay ?: return
        while (playing.result == null) {
            delay(MILLIS_PER_SECOND / MiniGame.TICKS_PER_SECOND)
            playing.tick()?.let { graph.reactions.play(it) }
            playing.result?.let { submit(Action.FinishGame(playing.gameId, it, newId())) }
        }
    }

    fun leaveGame() {
        gamePlay?.input(GameInput.Back)
        gamePlay = null
    }

    fun sceneEnded(number: Int) = queue.update { waiting -> waiting.filter { it.number != number } }

    fun change(edit: (AppPreferences) -> AppPreferences) {
        viewModelScope.launch { graph.updatePreferences(edit) }
    }

    fun finishWelcome() = change { it.copy(welcomed = true, callsDeclined = !graph.canCall) }

    fun openCallSettings() {
        val context = graph.context
        val screens = listOf(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()),
        )
        screens.firstOrNull { screen ->
            try {
                context.startActivity(screen.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            } catch (_: ActivityNotFoundException) {
                false
            }
        }
    }

    fun keepPet(deviceId: String) {
        viewModelScope.launch { graph.sync.keep(deviceId) }
    }

    private fun submit(action: Action) {
        viewModelScope.launch { graph.repository.submit(action) }
    }

    private fun newId(): String = UUID.randomUUID().toString()

    companion object {
        private const val GREETING = "classic:greet"
        private const val SHORTEST_TICK_MS = 60L
        private const val PAST_THE_MINUTE_MS = 40L
        private const val MILLIS_PER_SECOND = 1000L

        @Composable
        fun create(): PetViewModel {
            val graph = LocalContext.current.appGraph
            return viewModel { PetViewModel(graph) }
        }
    }
}
