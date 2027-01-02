package com.egelon.digitalpet.core.contract

import com.egelon.digitalpet.core.TestContent
import com.egelon.digitalpet.core.catalog.GameInput
import com.egelon.digitalpet.core.content.GameDef
import com.egelon.digitalpet.core.content.GameInputKind
import com.egelon.digitalpet.core.content.RulesetDef
import com.egelon.digitalpet.core.model.Action
import com.egelon.digitalpet.core.model.Now
import com.egelon.digitalpet.core.model.Stage
import com.egelon.digitalpet.core.scenarios.full
import com.egelon.digitalpet.core.scenarios.scenario
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameContract {
    private val content = TestContent.content
    private val simulation = TestContent.simulation

    @Test
    fun randomInputAlwaysFinishes() = content.rulesets.values.forEach { ruleset -> content.games.values.forEach { finishes(it, ruleset) } }

    private fun finishes(def: GameDef, ruleset: RulesetDef) {
        val screen = content.screens.getValue(ruleset.screen)
        val art = content.art(ruleset.screen)
        repeat(50) { seed ->
            scenario("${def.id} finishes", ruleset.id) {
                start(species = ruleset.fallbacks.getValue(Stage.CHILD), at = "12:00") { full().copy(rngSeed = seed.toLong()) }
                assertEquals(null, submit(Action.StartGame(def.id, uuid())).refusal)
                val random = Random(seed)
                val session = simulation.startGame(def.id, pet)
                var ticks = 0
                while (session.result == null && ticks < 30 * 600) {
                    if (random.nextInt(10) == 0) {
                        val rotate = GameInputKind.ROTATE in def.inputs && random.nextBoolean()
                        session.input(
                            if (rotate) GameInput.Rotate(random.nextInt(-3, 4))
                            else GameInput.Tap(random.nextInt(art.columns), random.nextInt(art.rows)),
                        )
                    }
                    session.tick()
                    val frame = session.frame()
                    assertEquals(screen.width to screen.height, frame.width to frame.height)
                    ticks++
                }
                val result = session.result
                assertNotNull("${def.id} must finish", result)
                val step = submit(Action.FinishGame(def.id, result!!, uuid()))
                assertTrue(step.state.happy in 0..15 && step.state.weight in 10..99)
            }
        }
    }

    @Test
    fun gamesReplayFromTheSameSeed() = content.games.keys.forEach { id ->
        val pet = simulation.start(Action.NewEgg("PIP", "seed"), Now(0, 0)).state
        val scores = List(2) {
            val session = simulation.startGame(id, pet)
            while (session.result == null) {
                session.input(GameInput.Tap(0, 0))
                session.tick()
            }
            session.result
        }
        assertEquals(scores[0], scores[1])
    }
}
