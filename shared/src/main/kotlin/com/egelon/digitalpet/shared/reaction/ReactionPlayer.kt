package com.egelon.digitalpet.shared.reaction

import android.app.NotificationManager
import android.media.AudioAttributes
import com.egelon.digitalpet.core.content.GameCue
import com.egelon.digitalpet.core.content.Haptic
import com.egelon.digitalpet.core.content.SceneDef
import com.egelon.digitalpet.core.model.Action
import com.egelon.digitalpet.core.model.EventName
import com.egelon.digitalpet.core.model.PetEvent
import com.egelon.digitalpet.shared.AppGraph
import com.egelon.digitalpet.shared.GameContent
import com.egelon.digitalpet.shared.Outcome
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

data class ScenePlay(val scene: SceneDef, val species: String, val speciesBefore: String)

class SceneBatch(val plays: List<ScenePlay>, val interrupts: Boolean)

class ReactionPlayer(private val graph: AppGraph) {
    private val speaker = Speaker(graph.context)
    private val buzzer = Buzzer(graph.context)
    private val notifications = graph.context.getSystemService(NotificationManager::class.java)
    private val plays = MutableSharedFlow<SceneBatch>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val scenes: SharedFlow<SceneBatch> = plays.asSharedFlow()

    suspend fun play(outcome: Outcome, silent: Boolean, buzzed: Boolean) {
        val game = graph.content()
        val events = shownEvents(outcome)
        val scenes = listOfNotNull(actionScene(game, outcome)) + events.mapNotNull { eventScene(game, it) }
        if (scenes.isNotEmpty()) plays.emit(SceneBatch(scenes, interrupts = outcome.action != null))
        if (silent || isQuiet() || !mayBeHeard(outcome)) return
        val reactions = events.mapNotNull { game.content.reactions[it.name] }
        val haptic = reactions.lastOrNull { it.haptic != null }?.haptic ?: Haptic.CONFIRM.takeIf { cared(outcome) }
        perform(reactions.lastOrNull { it.sound != null }?.sound, haptic.takeUnless { buzzed })
    }

    suspend fun play(cue: GameCue) {
        if (!isQuiet()) perform(cue.sound, cue.haptic)
    }

    private suspend fun perform(sound: String?, haptic: Haptic?) {
        val preferences = graph.preferences()
        if (preferences.haptics && haptic != null) buzzer.play(haptic)
        if (graph.soundOn(preferences) && sound != null) {
            val def = graph.content().content.sounds.getValue(sound)
            val usage = if (graph.isOpen) AudioAttributes.USAGE_GAME else AudioAttributes.USAGE_NOTIFICATION
            graph.scope.launch { speaker.play(def, usage) }
        }
    }

    suspend fun isCall(outcome: Outcome): Boolean {
        if (!mayBeHeard(outcome)) return false
        val reactions = graph.content().content.reactions
        return outcome.step.events.any { reactions[it.name]?.haptic == Haptic.ATTENTION }
    }

    suspend fun play(sceneId: String, species: String) {
        val scene = graph.content().content.scenes.getValue(sceneId)
        plays.emit(SceneBatch(listOf(ScenePlay(scene, species, species)), interrupts = true))
    }

    private fun isQuiet(): Boolean = when (notifications.currentInterruptionFilter) {
        NotificationManager.INTERRUPTION_FILTER_ALL, NotificationManager.INTERRUPTION_FILTER_UNKNOWN -> false
        else -> true
    }

    private fun mayBeHeard(outcome: Outcome): Boolean =
        outcome.action != null || outcome.step.state.activePeriods.contains(outcome.now)

    private fun cared(outcome: Outcome): Boolean = outcome.action is Action.Do && outcome.step.refusal == null

    private fun actionScene(game: GameContent, outcome: Outcome): ScenePlay? {
        val action = outcome.action as? Action.Do ?: return null
        if (outcome.step.refusal != null) return null
        val rows = game.content.activities.getValue(action.activityId).scene
        val before = outcome.step.before
        val scene = game.simulation.sceneOf(rows, before, outcome.now)
        return ScenePlay(game.content.scenes.getValue(scene), before.species, before.species)
    }

    private fun eventScene(game: GameContent, event: PetEvent): ScenePlay? =
        game.content.reactions[event.name]?.scene?.let {
            ScenePlay(game.content.scenes.getValue(it), event.species, event.fromSpecies ?: event.species)
        }

    companion object {
        private const val MAX_EVENTS = 3

        internal fun shownEvents(outcome: Outcome): List<PetEvent> {
            val events = outcome.step.events
            return EventName.entries.mapNotNull { name -> events.withIndex().lastOrNull { it.value.name == name } }
                .sortedBy { it.index }
                .map { it.value }
                .takeLast(MAX_EVENTS)
        }
    }
}
