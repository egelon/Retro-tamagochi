package com.egelon.digitalpet.core.contract

import com.egelon.digitalpet.core.TestContent
import com.egelon.digitalpet.core.catalog.Catalog
import com.egelon.digitalpet.core.catalog.GameInput
import com.egelon.digitalpet.core.catalog.GameSetup
import com.egelon.digitalpet.core.catalog.PoopJump
import com.egelon.digitalpet.core.catalog.PoopJumpState
import com.egelon.digitalpet.core.model.Action
import com.egelon.digitalpet.core.model.Now
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.Rng
import com.egelon.digitalpet.core.model.Stage
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PoopJumpContract {
    private val content = TestContent.content
    private val tap = GameInput.Tap(0, 0)
    private val pets = content.pets.values.filter { it.def.stage != Stage.EGG }.map { it.def.id }

    @Test
    fun `every pet can win by jumping just in time`() = pets.forEach { species ->
        repeat(20) { seed -> assertEquals(species, 5, play(species, seed) { it.isComing && ticksToTouch(it) <= 4 }) }
    }

    @Test
    fun `a player with human reactions usually wins`() = pets.forEach { species ->
        val wins = (0 until 200).count { seed ->
            val random = Random(seed)
            var round = -1
            var early = 0
            play(species, seed) {
                if (it.outcomes.size != round) {
                    round = it.outcomes.size
                    early = 6 + random.nextInt(-6, 7)
                }
                it.isComing && it.poopTicks >= 10 && ticksToTouch(it) <= early
            } >= 3
        }
        println("poop jump: $species wins $wins of 200")
        assertTrue("$species wins only $wins of 200", wins >= 120)
    }

    @Test
    fun `tapping all the time rarely wins`() = pets.forEach { species ->
        val wins = (0 until 200).count { seed -> play(species, seed) { true } >= 3 }
        println("poop jump: $species wins $wins of 200 by mashing")
        assertTrue("$species wins $wins of 200 by mashing", wins <= 50)
    }

    @Test
    fun `standing still never clears a poop`() = pets.forEach { assertEquals(it, 0, play(it, 1) { false }) }

    private fun ticksToTouch(state: PoopJumpState): Int =
        generateSequence(state) { it.copy(poopTicks = it.poopTicks + 1) }.takeWhile { !it.isTouching }.take(200).count()

    private fun play(species: String, seed: Int, tapsNow: (PoopJumpState) -> Boolean): Int {
        val egg = TestContent.simulation.start(Action.NewEgg("PIP", "jump"), Now(0, 0)).state
        val pet: PetState = egg.copy(species = species, stage = content.pet(species).def.stage)
        val def = content.games.getValue(PoopJump.id)
        val game = Catalog.game(PoopJump.id) as PoopJump
        var state = game.start(pet, def.params, Rng(seed * 7919L), GameSetup(def.id, content))
        while (game.result(state) == null) {
            if (tapsNow(state)) state = game.onInput(state, tap)
            state = game.onTick(state)
        }
        return state.outcomes.count { it }
    }
}
