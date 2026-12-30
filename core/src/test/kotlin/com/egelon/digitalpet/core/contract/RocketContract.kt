package com.egelon.digitalpet.core.contract

import com.egelon.digitalpet.core.TestContent
import com.egelon.digitalpet.core.catalog.GameInput
import com.egelon.digitalpet.core.catalog.GameSetup
import com.egelon.digitalpet.core.catalog.Rocket
import com.egelon.digitalpet.core.catalog.RocketState
import com.egelon.digitalpet.core.model.Action
import com.egelon.digitalpet.core.model.Now
import com.egelon.digitalpet.core.model.Rng
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val GAMES = 300
private const val PRESS_TICKS = 5
private const val LOOK_AHEAD = 16

class RocketContract {
    private val content = TestContent.content
    private val params = content.games.getValue(Rocket.id).params
    private val left = GameInput.Tap(0, 0)
    private val right = GameInput.Tap(20, 0)
    private val moves = mapOf(0 to null, -1 to left, 1 to right)

    private fun number(name: String) = params.getValue(name).jsonPrimitive.int

    private fun start(seed: Int): RocketState {
        val egg = TestContent.simulation.start(Action.NewEgg("PIP", "rocket"), Now(0, 0)).state
        val def = content.games.getValue(Rocket.id)
        return Rocket.start(egg.copy(species = "classic:child"), params, Rng(seed * 7919L), GameSetup(def.id, content))
    }

    private fun play(seed: Int, watch: (RocketState) -> Unit = {}, move: (RocketState) -> GameInput?): RocketState {
        var state = start(seed)
        while (Rocket.result(state) == null) {
            move(state)?.let { state = Rocket.onInput(state, it) }
            state = Rocket.onTick(state)
            watch(state)
        }
        return state
    }

    private fun playWatching(seed: Int, reaction: (Int) -> Int): RocketState = play(seed) { state ->
        if (state.clock % PRESS_TICKS == 0) moves[plan(state, reaction)] else null
    }

    private fun plan(state: RocketState, reaction: (Int) -> Int): Int {
        val seen = state.asteroids.filterIndexed { index, asteroid ->
            index !in state.hits && !state.isGone(index) && asteroid.tickOf(state.sky.visibleAfter) + reaction(index) <= state.clock
        }
        if (seen.isEmpty()) return 0
        fun isFree(column: Int, tick: Int) = seen.none {
            it.column == column && it.fallenAt(tick) in state.sky.touchesAfter until state.sky.goneAfter
        }
        var costs = List(Rocket.COLUMNS) { 0 }
        var best = List(Rocket.COLUMNS) { 0 }
        for (step in LOOK_AHEAD downTo 0) {
            val from = state.clock + step * PRESS_TICKS
            val options = List(Rocket.COLUMNS) { column ->
                moves.keys.filter { column + it in 0 until Rocket.COLUMNS }.map { move ->
                    val crashes = (1..PRESS_TICKS).count { !isFree(column + move, from + it) }
                    move to costs[column + move] + crashes * 100 + if (move == 0) 0 else 1
                }.minBy { it.second }
            }
            costs = options.map { it.second }
            best = options.map { it.first }
        }
        return best[state.column]
    }

    @Test
    fun `an attentive player can dodge all twenty`() = repeat(GAMES) { seed ->
        val end = playWatching(seed) { 6 }
        assertEquals("seed $seed", listOf(20, 0, 3), listOf(end.asteroids.size, end.hits.size, Rocket.result(end)!!.score))
    }

    @Test
    fun `slow reactions lose games and doing nothing always does`() {
        fun wins(ticks: Double, spread: Double) = (0 until GAMES).count { seed ->
            val random = java.util.Random(seed.toLong())
            val delays = List(20) { (ticks + random.nextGaussian() * spread).toInt().coerceAtLeast(3) }
            playWatching(seed) { delays[it] }.triesLeft > 0
        }
        val quick = wins(9.0, 2.0)
        val average = wins(13.0, 3.0)
        val slow = wins(18.0, 4.0)
        val idle = (0 until GAMES).count { seed -> play(seed) { null }.triesLeft > 0 }
        println("rocket: quick, average, slow and idle players win $quick, $average, $slow and $idle of $GAMES")
        assertTrue("$quick $average $slow $idle", quick > average && average in GAMES / 2..GAMES * 9 / 10 && slow < GAMES / 2 && idle <= GAMES / 20)
    }

    @Test
    fun `at most two fall at once, mostly one, and speeds and pauses vary`() {
        val counts = IntArray(4)
        var together = 0
        var apart = 0
        repeat(GAMES) { seed ->
            play(seed, watch = { state ->
                counts[state.falling.size]++
                if (state.falling.size == 2) if (state.falling.distinctBy { it.column }.size == 1) together++ else apart++
            }) { null }
        }
        val asteroids = (0 until GAMES).flatMap { start(it).asteroids }
        println("rocket: ${counts.toList()} ticks with 0, 1, 2 and 3 asteroids; pairs in one column $together, in two $apart")
        assertEquals(0, counts[3])
        assertTrue(counts[1] > 2 * counts[2] && together > 0 && apart > 0)
        assertEquals((number("slowest")..number("fastest")).toSet(), asteroids.map { it.speed }.toSet())
        assertEquals(setOf(0, 1, 2), asteroids.map { it.column }.toSet())
    }

    @Test
    fun `the rocket stops at the sides, by button and by bezel`() {
        val state = start(1)
        fun after(vararg inputs: GameInput) = inputs.fold(state, Rocket::onInput).column
        assertEquals(listOf(1, 0, 0, 0), listOf(after(), after(left), after(left, left), after(left, left, left)))
        assertEquals(listOf(2, 2, 1), listOf(after(right), after(right, right), after(right, right, left)))
        assertEquals(listOf(2, 0), listOf(after(GameInput.Rotate(2)), after(GameInput.Rotate(-1), GameInput.Rotate(-1))))
    }

    @Test
    fun `every collision takes one try and the third ends the game`() {
        var cues = 0
        val end = play(3, watch = { if (Rocket.cue(it) != null) cues++ }) { state ->
            val next = state.falling.firstOrNull()?.column ?: state.column
            if (next < state.column) left else if (next > state.column) right else null
        }
        assertEquals(listOf(3, 0, 3), listOf(end.hits.size, end.triesLeft, cues))
        assertEquals(0, Rocket.result(end)!!.score)
        assertTrue(end.asteroids.indices.count(end::isGone) < 17)
    }
}
