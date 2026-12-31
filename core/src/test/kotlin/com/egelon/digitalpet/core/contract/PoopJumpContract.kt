package com.egelon.digitalpet.core.contract

import com.egelon.digitalpet.core.TestContent
import com.egelon.digitalpet.core.catalog.Catalog
import com.egelon.digitalpet.core.catalog.GameInput
import com.egelon.digitalpet.core.catalog.GameSetup
import com.egelon.digitalpet.core.catalog.MiniGame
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
        assertTrue("$species: $good, $fair, $sloppy", good >= GAMES / 2 && fair in GAMES / 6..GAMES / 2 && sloppy <= GAMES / 7)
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
        val tracks = (0 until 20).map { seed -> play("classic:child", seed) { false } }
        val close = tracks.sumOf { game -> game.track.zipWithNext().count { (a, b) -> b - a < game.canvas.width } }
        val pauses = tracks.flatMap { game ->
            game.track.zipWithNext().mapIndexed { round, (a, b) -> (b - a) * MiniGame.TICKS_PER_SECOND / game.rules.speedAt(round + 1) }
        }
        println("poop jump: $close of ${pauses.size} close together, ${pauses.min()} to ${pauses.max()} ticks apart")
        assertTrue("$close close together", close >= pauses.size / 10)
        assertTrue("${pauses.sorted()}", pauses.count { it < 35 } > pauses.size / 10 && pauses.count { it > 75 } > pauses.size / 10)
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
            (it.canvas.width - it.poopLeft) * MiniGame.TICKS_PER_SECOND >= REACTION * it.speed && ticksToTouch(it) <= early
        }.score > 0
    }

    private fun ticksToTouch(state: PoopJumpState): Int {
        val touching = state.petSize.first - PoopJump.PET_MARGIN - PoopJump.POOP_MARGIN - 1
        val left = (state.track[state.round] - touching) * MiniGame.TICKS_PER_SECOND - state.travelled
        return maxOf(0, (left + state.speed - 1) / state.speed)
    }

    private fun play(species: String, seed: Int, cues: MutableList<String> = mutableListOf(), tapsNow: (PoopJumpState) -> Boolean): PoopJumpState {
        val egg = TestContent.simulation.start(Action.NewEgg("PIP", "jump"), Now(0, 0)).state
        val pet: PetState = egg.copy(species = species, stage = content.pet(species).def.stage)
        val def = content.games.getValue(PoopJump.id)
        val game = Catalog.game(PoopJump.id) as PoopJump
        var state = game.start(pet, def.params, Rng(seed * 7919L), GameSetup(def.id, content, content.pet(species).def.screen))
        while (game.result(state) == null) {
            if (tapsNow(state)) state = game.onInput(state, tap)
            state = game.onTick(state)
            game.cue(state)?.let(cues::add)
        }
        return state
    }
}
