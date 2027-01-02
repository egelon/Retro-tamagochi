package com.egelon.digitalpet.shared

import androidx.compose.ui.geometry.Offset
import com.egelon.digitalpet.core.model.EventName
import com.egelon.digitalpet.core.model.PetEvent
import com.egelon.digitalpet.core.model.Action
import com.egelon.digitalpet.core.model.Step
import com.egelon.digitalpet.shared.reaction.ReactionPlayer
import com.egelon.digitalpet.shared.reaction.Synthesizer
import com.egelon.digitalpet.shared.ui.retro.GestureTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReactionTest {
    @Test
    fun `every sound renders to its written length`() = TestGame.game.content.sounds.values.forEach { sound ->
        val samples = Synthesizer.render(sound)
        assertEquals(sound.id, sound.notes.sumOf { it.lengthMs } * Synthesizer.SAMPLE_RATE / 1000.0, samples.size.toDouble(), 20.0)
        assertTrue(sound.id, samples.any { it > 5000 } && samples.any { it < -5000 })
    }

    @Test
    fun `a splat is noise that gets duller`() {
        val samples = Synthesizer.render(TestGame.game.content.sounds.getValue("classic:splat"))
        fun turns(from: Int, to: Int) = (from + 1 until to).count { samples[it - 1] >= 0 != samples[it] >= 0 }.toDouble() / (to - from)
        val third = samples.size / 3
        assertTrue(turns(0, third) > 2 * turns(2 * third, samples.size))
        assertEquals(samples.toList(), Synthesizer.render(TestGame.game.content.sounds.getValue("classic:splat")).toList())
    }

    @Test
    fun `a long catch-up shows only the last event of each kind`() {
        val names = listOf(EventName.Called, EventName.Pooped, EventName.Called, EventName.Slept, EventName.Pooped, EventName.Evolved)
        val pet = TestGame.game.simulation.start(Action.NewEgg("PIP", "a"), TestClock(0).now()).state
        val events = names.mapIndexed { index, name -> PetEvent(name, index.toLong(), "a", "classic:egg") }
        val outcome = Outcome(null, Step(pet, events), TestClock(0).now(), Origin.APP)
        assertEquals(listOf(EventName.Slept, EventName.Pooped, EventName.Evolved), ReactionPlayer.shownEvents(outcome).map { it.name })
    }

    @Test
    fun `rubbing back and forth is a stroke and a straight drag is not`() {
        val rub = GestureTracker(10).apply { listOf(40f, -40f, 40f).forEach { move(Offset(it, 2f)) } }
        val drag = GestureTracker(10).apply { repeat(10) { move(Offset(12f, 3f)) } }
        assertTrue(rub.isRub)
        assertFalse(drag.isRub)
    }
}
