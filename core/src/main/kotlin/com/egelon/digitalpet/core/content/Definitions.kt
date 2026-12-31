package com.egelon.digitalpet.core.content

import com.egelon.digitalpet.core.lang.Condition
import com.egelon.digitalpet.core.lang.Effect
import com.egelon.digitalpet.core.model.EventName
import com.egelon.digitalpet.core.model.PetParams
import com.egelon.digitalpet.core.model.Stage
import com.egelon.digitalpet.core.model.Var
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
data class PoseDef(val frames: List<String>, val frameMs: Int)

@Serializable
data class EvolutionRow(val to: String, @SerialName("when") val condition: Condition? = null)

@Serializable
data class PetDef(
    val id: String,
    val replaces: List<String>,
    val stage: Stage,
    val screen: String,
    val params: PetParams,
    val poses: Map<String, PoseDef>,
    val evolvesTo: List<EvolutionRow>,
)

@Serializable
data class ActivityMenu(val icon: String, val group: String, val order: Int)

@Serializable
data class SceneRow(@SerialName("when") val condition: Condition? = null, val scene: String)

@Serializable
enum class Gesture {
    @SerialName("stroke")
    STROKE,

    @SerialName("swipe-poop")
    SWIPE_POOP,
}

@Serializable
data class ActivityDef(
    val id: String,
    val menu: ActivityMenu? = null,
    val gesture: Gesture? = null,
    val refuseIf: Condition?,
    @Serializable(SceneRowsSerializer::class) val scene: List<SceneRow>,
    val effects: List<Effect>? = null,
    val code: String? = null,
)

@Serializable
data class GameMenu(val icon: String, val order: Int)

@Serializable
enum class GameInputKind {
    @SerialName("tap")
    TAP,

    @SerialName("rotate")
    ROTATE,
}

@Serializable
data class GameDef(
    val id: String,
    val logic: String,
    val menu: GameMenu,
    val screen: String,
    val inputs: List<GameInputKind>,
    val refuseIf: Condition?,
    val params: JsonObject,
    val rewards: List<Effect>,
    val cues: Map<String, GameCue> = emptyMap(),
)

@Serializable
data class GameCue(val sound: String? = null, val haptic: Haptic? = null)

@Serializable
data class Globals(
    val careCallWindow: Int,
    val babyCallWindow: Int,
    val disciplineCallWindow: Int,
    val lightsWindow: Int,
    val maxPoops: Int,
    val poopInterval: Int,
    val babyPoopInterval: Int,
    val firstPoop: Int,
    val firstHunger: Int,
    val firstHappy: Int,
    val startHunger: Int,
    val startHappy: Int,
    val napAfter: Int,
    val napLength: Int,
    val neglectLimit: Int,
    val untreatedSicknessLimit: Int,
    val sicknessLimit: Int,
    val oldAgeMistakeLimit: Int,
    val oldAgeShrinkDivisor: Int,
    val disciplineStep: Int,
)

@Serializable
data class RulesetDef(
    val id: String,
    val minuteRules: List<String>,
    val schedulerChecks: List<String>,
    val globals: Globals,
    val vars: Map<String, Var>,
    val start: String,
    val screen: String,
    val fallbacks: Map<Stage, String>,
    @Serializable(SelectionSerializer::class) val activities: Selection,
    @Serializable(SelectionSerializer::class) val games: Selection,
)

sealed interface Selection {
    data object All : Selection
    data class Only(val ids: List<String>) : Selection

    operator fun contains(id: String): Boolean = when (this) {
        All -> true
        is Only -> id in ids
    }
}

@Serializable
data class NeedDef(
    @SerialName("when") val condition: Condition,
    val icon: String,
    val quickActions: List<String> = emptyList(),
    val open: String? = null,
    val notify: String? = null,
)

@Serializable
enum class Haptic {
    @SerialName("attention")
    ATTENTION,

    @SerialName("confirm")
    CONFIRM,

    @SerialName("reject")
    REJECT,
}

@Serializable
data class ReactionDef(val sound: String? = null, val haptic: Haptic? = null, val scene: String? = null)

typealias Reactions = Map<EventName, ReactionDef>

@Serializable
data class NamesDef(val names: List<String>)

@Serializable
enum class PetMoment {
    @SerialName("before")
    BEFORE,
}

@Serializable
data class TrackDef(
    val pet: String? = null,
    val prop: String? = null,
    val effect: String? = null,
    @SerialName("as") val moment: PetMoment? = null,
    val at: List<Int>? = null,
    val moveTo: List<Int>? = null,
    val fromMs: Int = 0,
    val toMs: Int? = null,
    val frames: List<Int>? = null,
    val frameMs: Int? = null,
)

@Serializable
data class SceneDef(val id: String, val screen: String, val lengthMs: Int, val tracks: List<TrackDef>)

@Serializable
data class ScreenDef(
    val id: String,
    val width: Int,
    val height: Int,
    val colors: Int,
    val palette: List<String>,
    val defaultLook: String,
    val basedOn: BasedOn? = null,
)

@Serializable
data class BasedOn(val screen: String, val shades: List<Int>)

@Serializable
data class TintDef(val dark: String, val light: String, val strength: Float)

@Serializable
data class LookDef(val id: String, val tint: TintDef, val dotGap: Float, val ghosting: Float, val scanlines: Float)

@Serializable
enum class Wave {
    @SerialName("square")
    SQUARE,

    @SerialName("triangle")
    TRIANGLE,

    @SerialName("noise")
    NOISE,
}

@Serializable(NoteSerializer::class)
data class Note(val pitch: String, val lengthMs: Int)

@Serializable
data class SoundDef(val id: String, val wave: Wave, val notes: List<Note>)

@Serializable
data class ThemePalette(
    val text: String,
    val dim: String,
    val accent: String,
    val panel: String,
    val heart: String,
    val ambient: String,
)

@Serializable
data class ThemeDef(
    val id: String,
    val gridSize: Int,
    val background: String,
    val font: String,
    val palette: ThemePalette,
)

@Serializable
data class FontDef(val id: String, val sheet: String, val glyphs: String, val height: Int, val spacing: Int, val lineGap: Int)
