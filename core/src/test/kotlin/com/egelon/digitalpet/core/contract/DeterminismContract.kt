package com.egelon.digitalpet.core.contract

import com.egelon.digitalpet.core.TestContent
import com.egelon.digitalpet.core.engine.after
import com.egelon.digitalpet.core.model.Action
import com.egelon.digitalpet.core.model.DAY_MS
import com.egelon.digitalpet.core.model.MINUTE_MS
import com.egelon.digitalpet.core.model.Now
import com.egelon.digitalpet.core.model.PlayerRecord
import com.egelon.digitalpet.core.model.Rng
import com.egelon.digitalpet.core.scenarios.perfectCare
import com.egelon.digitalpet.core.scenarios.scenario
import kotlin.random.Random
import kotlin.time.Duration.Companion.hours
import org.junit.Assert.assertEquals
import org.junit.Test

class DeterminismContract {
    private val simulation = TestContent.simulation

    @Test
    fun catchUpIsSplitInvariant() {
        val random = Random(7)
        TestContent.content.rulesets.keys.forEach { ruleset ->
            repeat(20) { round ->
                val start = Now(20_000 * DAY_MS + random.nextLong(DAY_MS), 120)
                val laid = simulation.start(Action.NewEgg("PIP", "egg-$round"), start, ruleset)
                val egg = laid.state
                val record = PlayerRecord().after(laid)
                val end = start.epochMs + random.nextLong(4 * DAY_MS)
                val middle = start.epochMs + random.nextLong(end - start.epochMs + 1)
                val whole = simulation.advanceTo(egg, Now(end, 120))
                val first = simulation.advanceTo(egg, Now(middle, 120))
                val second = simulation.advanceTo(first.state, Now(end, 120))
                assertEquals(whole.state, second.state)
                assertEquals(whole.events, first.events + second.events)
                assertEquals(record.after(whole), record.after(first).after(second))
            }
        }
    }

    @Test
    fun nextEventMatchesCatchUp() = scenario("nextEventAt agrees with advanceTo") {
        start(at = "10:00")
        repeat(40) {
            val next = simulation.nextEventAt(pet, now)
            val justBefore = simulation.advanceTo(pet, Now(next - MINUTE_MS, 0))
            assertEquals(0, justBefore.events.size)
            wait(((next - nowMs) / MINUTE_MS + 1).let { it * MINUTE_MS }.let { kotlin.time.Duration.parse("${it}ms") })
            perfectCare()
        }
    }

    @Test
    fun clockSetBackDoesNothing() = scenario("a clock set back changes nothing") {
        start(species = "classic:child", at = "12:00")
        wait(1.hours)
        assertEquals(pet, simulation.advanceTo(pet, Now(nowMs - 5 * DAY_MS, 0)).state)
    }

    @Test
    fun rngIsStable() {
        val rng = Rng(1234567)
        assertEquals(listOf(6457827717110365317L, 3203168211198807973L, -8629252141511181193L), List(3) { rng.nextLong() })
    }
}
