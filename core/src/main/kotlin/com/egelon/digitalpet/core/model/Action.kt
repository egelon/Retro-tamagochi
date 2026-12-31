package com.egelon.digitalpet.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class GameResult(val score: Int)

@Serializable
sealed interface Action {
    val uuid: String

    @Serializable
    @SerialName("do")
    data class Do(val activityId: String, override val uuid: String) : Action

    @Serializable
    @SerialName("startGame")
    data class StartGame(val gameId: String, override val uuid: String) : Action

    @Serializable
    @SerialName("finishGame")
    data class FinishGame(val gameId: String, val result: GameResult, override val uuid: String) : Action

    @Serializable
    @SerialName("newEgg")
    data class NewEgg(val name: String, override val uuid: String, val rulesetId: String? = null) : Action

    @Serializable
    @SerialName("pause")
    data class Pause(override val uuid: String) : Action

    @Serializable
    @SerialName("resume")
    data class Resume(override val uuid: String) : Action

    @Serializable
    @SerialName("setActivePeriod")
    data class SetActivePeriod(val days: DayKind, val period: ActivePeriod, override val uuid: String) : Action

    @Serializable
    @SerialName("debug")
    data class Debug(val change: DebugChange, override val uuid: String) : Action
}

@Serializable
sealed interface DebugChange {
    @Serializable
    @SerialName("species")
    data class SetSpecies(val species: String) : DebugChange

    @Serializable
    @SerialName("stage")
    data class SetStage(val stage: Stage) : DebugChange

    @Serializable
    @SerialName("ruleset")
    data class SetRuleset(val rulesetId: String) : DebugChange

    @Serializable
    @SerialName("value")
    data class SetValue(val name: String, val value: Int) : DebugChange

    @Serializable
    @SerialName("seed")
    data class SetSeed(val seed: Long) : DebugChange

    @Serializable
    @SerialName("event")
    data class Raise(val event: EventName) : DebugChange
}
