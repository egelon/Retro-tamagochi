package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.model.GameResult
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.Rng
import com.egelon.digitalpet.core.pixel.PixelFrame
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive

data class HigherLowerState(
    val canvas: GameCanvas,
    val rounds: Int,
    val winsNeeded: Int,
    val seed: Long,
    val shown: Int,
    val revealed: Int? = null,
    val outcomes: List<Boolean> = emptyList(),
    val ticks: Int = 0,
) {
    val isOver: Boolean get() = outcomes.size == rounds && revealed == null
}

object HigherLower : MiniGame<HigherLowerState> {
    override val id = "classic:higher-lower"
    private const val HIGHEST = 9
    private const val HOLD_TICKS = 40
    private const val END_TICKS = 66
    private const val PET_CENTER = 14
    private const val DIGIT_LEFT = 23
    private const val DIGITS = "digits.sprite"
    private const val ARROWS = "arrows.sprite"

    override fun start(pet: PetState, params: JsonObject, rng: Rng, setup: GameSetup): HigherLowerState {
        val shown = roll(rng)
        return HigherLowerState(
            canvas = GameCanvas.of(pet.species, setup),
            rounds = params.getValue("rounds").jsonPrimitive.int,
            winsNeeded = params.getValue("winsNeeded").jsonPrimitive.int,
            seed = rng.seed,
            shown = shown,
        )
    }

    override fun onInput(g: HigherLowerState, input: GameInput): HigherLowerState {
        if (input !is GameInput.Tap || g.revealed != null || g.isOver) return g
        val rng = Rng(g.seed)
        val next = roll(rng)
        val right = if (input.x < g.canvas.width / 2) next <= g.shown else next >= g.shown
        return g.copy(seed = rng.seed, revealed = next, outcomes = g.outcomes + right, ticks = 0)
    }

    override fun onTick(g: HigherLowerState): HigherLowerState {
        val next = g.copy(ticks = g.ticks + 1)
        val revealed = g.revealed ?: return next
        return if (next.ticks < HOLD_TICKS) next else next.copy(shown = revealed, revealed = null, ticks = 0)
    }

    override fun frame(g: HigherLowerState): PixelFrame = g.canvas.run {
        draw {
            rounds(g.outcomes, g.rounds)
            when {
                g.isOver -> pet(if (g.outcomes.count { it } >= g.winsNeeded) "happy" else "sad", g.ticks, width / 2)
                g.revealed != null -> {
                    pet(if (g.outcomes.last()) "happy" else "sad", g.ticks, PET_CENTER)
                    sprite(DIGITS, g.revealed - 1, DIGIT_LEFT, height / 2 - 3)
                }
                else -> {
                    pet("idle", g.ticks, PET_CENTER)
                    sprite(DIGITS, g.shown - 1, DIGIT_LEFT, height / 2 - 3)
                    sprite(ARROWS, 0, 0, height / 2 - 1)
                    sprite(ARROWS, 1, width - 3, height / 2 - 1)
                }
            }
        }
    }

    override fun result(g: HigherLowerState): GameResult? =
        if (g.isOver && g.ticks >= END_TICKS) GameResult(g.outcomes.count { it }) else null

    private fun roll(rng: Rng): Int = rng.nextInt(HIGHEST) + 1
}
