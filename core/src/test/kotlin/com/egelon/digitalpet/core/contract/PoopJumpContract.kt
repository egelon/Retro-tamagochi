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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val GAMES = 200
private const val REACTION = 8

class PoopJumpContract {
    private val content = TestContent.content
    private val tap = GameInput.Tap(0, 0)
    private val pets = content.pets.values.filter { it.def.stage != Stage.EGG }.map { it.def.id }

    @Test
    fun `every pet can jump over all fifteen poops`() = pets.forEach { species ->
        repeat(40) { seed ->
            val end = play(species, seed) { it.isComing && ticksToTouch(it) <= 2 + it.leeway / 2 }
            assertEquals("$species $seed", listOf(15, 0, 5), listOf(end.outcomes.size, end.hits, end.score))
        }
    }

    @Test
    fun `good timing wins and sloppy timing does not`() = pets.forEach { species ->
        val good = wins(species, spread = 1.5)
        val fair = wins(species, spread = 2.5)
        val sloppy = wins(species, spread = 4.0)
        println("poop jump: $species wins $good, $fair and $sloppy of $GAMES with good, fair and sloppy timing")
        assertTrue("$species: $good, $fair, $sloppy", good >= GAMES * 3 / 4 && fair in GAMES / 5..GAMES * 3 / 4 && sloppy <= GAMES / 5)
    }

    @Test
    fun `tapping all the time does not win`() = pets.forEach { species ->
        val wins = (0 until GAMES).count { seed -> play(species, seed) { true }.score > 0 }
        println("poop jump: $species wins $wins of $GAMES by mashing")
        assertTrue("$species wins $wins of $GAMES by mashing", wins <= GAMES / 20)
    }

    @Test
    fun `three jumped poops are a point and every touched poop takes one away`() {
        val end = play("classic:child", 1) { false }
        assertEquals(listOf(0, 15, 0), listOf(end.points, end.hits, end.score))
        fun scoreOf(hits: Int) = end.copy(outcomes = List(15) { it >= hits }).score
        assertEquals(listOf(5, 3, 2, 1, 0, 0), List(6, ::scoreOf))
    }

    @Test
    fun `every touched poop splats once`() {
        val cues = mutableListOf<String>()
        val end = play("classic:child", 5, cues) { it.round % 2 == 0 && it.isComing && ticksToTouch(it) <= 2 + it.leeway / 2 }
        assertEquals(7, end.hits)
        assertEquals(List(7) { PoopJump.SPLAT }, cues)
    }

    @Test
    fun `the poops come at uneven distances`() {
        val waits = (0 until 20).flatMap { seed ->
            val seen = mutableMapOf<Int, Int>()
            play("classic:child", seed) { state -> seen.merge(state.round, if (state.isComing) 0 else 1, Int::plus).let { false } }
            seen.values
        }
        assertTrue("${waits.sorted()}", waits.count { it < 15 } > 30 && waits.count { it > 40 } > 30)
    }

    private fun wins(species: String, spread: Double): Int = (0 until GAMES).count { seed ->
        val random = java.util.Random(seed.toLong())
        var poop = -1
        var early = 0
        play(species, seed) {
            if (it.outcomes.size != poop) {
                poop = it.outcomes.size
                early = (2 + it.leeway / 2.0 + random.nextGaussian() * spread).toInt()
            }
            it.isComing && it.poopTicks >= REACTION && ticksToTouch(it) <= early
        }.score > 0
    }

    private fun ticksToTouch(state: PoopJumpState): Int =
        generateSequence(state) { it.copy(poopTicks = it.poopTicks + 1) }.takeWhile { !it.isTouching }.take(200).count()

    private fun play(species: String, seed: Int, cues: MutableList<String> = mutableListOf(), tapsNow: (PoopJumpState) -> Boolean): PoopJumpState {
        val egg = TestContent.simulation.start(Action.NewEgg("PIP", "jump"), Now(0, 0)).state
        val pet: PetState = egg.copy(species = species, stage = content.pet(species).def.stage)
        val def = content.games.getValue(PoopJump.id)
        val game = Catalog.game(PoopJump.id) as PoopJump
        var state = game.start(pet, def.params, Rng(seed * 7919L), GameSetup(def.id, content))
        while (game.result(state) == null) {
            if (tapsNow(state)) state = game.onInput(state, tap)
            state = game.onTick(state)
            game.cue(state)?.let(cues::add)
        }
        return state
    }
}
