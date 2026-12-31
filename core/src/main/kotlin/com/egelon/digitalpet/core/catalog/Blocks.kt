package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.content.Content
import com.egelon.digitalpet.core.engine.RuleCtx
import com.egelon.digitalpet.core.model.GameResult
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.Rng
import com.egelon.digitalpet.core.model.Step
import com.egelon.digitalpet.core.pixel.PixelFrame
import kotlinx.serialization.json.JsonObject

interface CodeBlock {
    val id: String
}

sealed interface RuleResult {
    val state: PetState

    data class Continue(override val state: PetState) : RuleResult
    data class Stop(override val state: PetState) : RuleResult
}

interface MinuteRule : CodeBlock {
    fun onMinute(s: PetState, ctx: RuleCtx): RuleResult
}

interface SchedulerCheck : CodeBlock {
    fun check(s: PetState, ctx: RuleCtx): Step?
}

interface CodeActivity : CodeBlock {
    fun perform(s: PetState, ctx: RuleCtx): Step
}

interface CustomCondition : CodeBlock {
    fun test(s: PetState, ctx: RuleCtx): Boolean
}

interface CustomEffect : CodeBlock {
    fun apply(s: PetState, ctx: RuleCtx): Step
}

interface ScreenEffect : CodeBlock {
    val colorCounts: Set<Int>

    fun apply(f: PixelFrame, progress: Float, colors: Int): PixelFrame
}

sealed interface GameInput {
    data class Tap(val x: Int, val y: Int) : GameInput
    data class Rotate(val steps: Int) : GameInput
    data object Back : GameInput
}

class GameSetup(val gameId: String, val content: Content, val screenId: String = content.games.getValue(gameId).screen)

interface MiniGame<G> : CodeBlock {
    val cues: Set<String> get() = emptySet()
    fun start(pet: PetState, params: JsonObject, rng: Rng, setup: GameSetup): G
    fun onInput(g: G, input: GameInput): G
    fun onTick(g: G): G
    fun frame(g: G): PixelFrame
    fun result(g: G): GameResult?
    fun cue(g: G): String? = null

    companion object {
        const val TICKS_PER_SECOND = 30
    }
}
