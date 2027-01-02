package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.model.GameResult
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.Rng
import com.egelon.digitalpet.core.pixel.PixelFrame
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive

data class LeftRightState(
    val canvas: GameCanvas,
    val rounds: Int,
    val winsNeeded: Int,
    val threshold: Int,
    val delayWin: Int,
    val delayLoss: Int,
    val seed: Long,
    val willWin: Boolean,
    val outcomes: List<Boolean> = emptyList(),
    val guess: Side? = null,
    val ticks: Int = 0,
) {
    enum class Side { LEFT, RIGHT }

    val delay: Int get() = ((if (willWin) delayWin else delayLoss) - 1) * LeftRight.DELAY_TICKS
    val isOver: Boolean get() = outcomes.size == rounds
}

object LeftRight : MiniGame<LeftRightState> {
    override val id = "classic:left-right"
    const val DELAY_TICKS = 10
    private const val ODDS = 16
    private const val HOLD_TICKS = 34
    private const val END_TICKS = 66
    private const val STEP_ASIDE = 6
    private const val MARKS = "marks.sprite"

    override fun start(pet: PetState, params: JsonObject, rng: Rng, setup: GameSetup): LeftRightState {
        val willWin = decide(rng, pet.params.gameThreshold)
        return LeftRightState(
            canvas = GameCanvas.of(pet.species, setup),
            rounds = params.getValue("rounds").jsonPrimitive.int,
            winsNeeded = params.getValue("winsNeeded").jsonPrimitive.int,
            threshold = pet.params.gameThreshold,
            delayWin = pet.params.gameDelayWin,
            delayLoss = pet.params.gameDelayLoss,
            seed = rng.seed,
            willWin = willWin,
        )
    }

    override fun onInput(g: LeftRightState, input: GameInput): LeftRightState {
        if (input !is GameInput.Tap || g.guess != null || g.isOver) return g
        val side = if (input.x < g.canvas.width / 2) LeftRightState.Side.LEFT else LeftRightState.Side.RIGHT
        return g.copy(guess = side, ticks = 0)
    }

    override fun onTick(g: LeftRightState): LeftRightState {
        val next = g.copy(ticks = g.ticks + 1)
        if (g.isOver || g.guess == null || next.ticks < g.delay + HOLD_TICKS) return next
        val rng = Rng(g.seed)
        val willWin = decide(rng, g.threshold)
        return next.copy(outcomes = g.outcomes + g.willWin, guess = null, ticks = 0, seed = rng.seed, willWin = willWin)
    }

    override fun frame(g: LeftRightState): PixelFrame = g.canvas.run {
        draw {
            val center = width / 2
            rounds(g.outcomes, g.rounds)
            val guess = g.guess
            if (g.isOver) {
                pet(if (g.outcomes.count { it } >= g.winsNeeded) "happy" else "sad", g.ticks, center)
            } else if (guess == null || g.ticks < g.delay) {
                pet("idle", g.ticks, center)
                sprite(MARKS, 0, 0, height / 2 - 2)
                sprite(MARKS, 0, width - 4, height / 2 - 2, mirrored = true)
            } else {
                val towardLeft = (guess == LeftRightState.Side.LEFT) == g.willWin
                pet("walk", g.ticks, center + if (towardLeft) -STEP_ASIDE else STEP_ASIDE, mirrored = !towardLeft)
                sprite(MARKS, if (g.willWin) 1 else 2, if (towardLeft) width - 6 else 1, 2)
            }
        }
    }

    override fun result(g: LeftRightState): GameResult? =
        if (g.isOver && g.ticks >= END_TICKS) GameResult(g.outcomes.count { it }) else null

    private fun decide(rng: Rng, threshold: Int): Boolean = rng.nextInt(ODDS) + threshold + 1 >= ODDS
}
