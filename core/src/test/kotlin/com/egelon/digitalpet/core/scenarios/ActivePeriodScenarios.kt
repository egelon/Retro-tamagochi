package com.egelon.digitalpet.core.scenarios

import com.egelon.digitalpet.core.contract.period
import com.egelon.digitalpet.core.model.Action
import com.egelon.digitalpet.core.model.ActivePeriods
import com.egelon.digitalpet.core.model.DayKind
import com.egelon.digitalpet.core.model.EventName
import com.egelon.digitalpet.core.model.Stage
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

private const val THURSDAY = 6

class ActivePeriodScenarios {
    private fun Scenario.reasons() = events.mapNotNull { it.reason }

    @Test
    fun evening() = scenario("an adult asks for the lights once and the light goes out at the end") {
        start(species = "classic:adult", at = "21:59") { full() }
        wait(1.minutes)
        expect("asleep with the lights on") { it.asleep && it.lightsOn }
        assertEquals(listOf(EventName.Called, EventName.Slept), events.map { it.name })
        assertEquals(listOf("lights"), reasons())
        wait(29.minutes)
        expect("no mistake yet") { it.careMistakes == 0 && it.lightsOn }
        wait(1.minutes)
        expect("one mistake and the light is out") { it.careMistakes == 1 && !it.lightsOn }
        act("classic:lights-on")
        expect("the light goes out again") { !it.lightsOn && it.careMistakes == 1 }
        wait(11.hours)
        assertEquals(EventName.Slept, events[1].name)
        assertEquals(EventName.Woke, events[2].name)
    }

    @Test
    fun darkBedtime() = scenario("a pet in the dark goes to bed silently") {
        start(species = "classic:child", at = "19:59") { full().copy(lightsOn = false) }
        wait(1.minutes)
        expect { it.asleep }
        assertEquals(listOf(EventName.Slept), events.map { it.name })
    }

    @Test
    fun habits() = scenario("a late riser sleeps in and still keeps to the period") {
        start(species = "classic:adult-shifter", at = "12:00") { full() }
        keepHours(ActivePeriods(period("07:00", "21:00"), period("07:00", "21:00")))
        wait(8.hours + 29.minutes)
        expect { !it.asleep }
        wait(1.minutes)
        expect { it.asleep }
        wait(12.hours + 29.minutes)
        expect { it.asleep }
        wait(1.minutes)
        expect { !it.asleep }
    }

    @Test
    fun weekend() = scenario("the pet sleeps in on Saturday") {
        start(species = "classic:adult", at = "12:00", day = THURSDAY) { full() }
        keepHours(ActivePeriods(period("07:00", "22:00"), period("10:00", "01:00")))
        waitEachMinute(19.hours) { perfectCare() }
        expect("up at seven on Friday") { !it.asleep }
        waitEachMinute(24.hours) { perfectCare() }
        expect("asleep at seven on Saturday") { it.asleep }
        waitEachMinute(3.hours) { perfectCare() }
        expect("up at ten") { !it.asleep }
        waitEachMinute(14.hours + 29.minutes) { perfectCare() }
        expect("still up after midnight") { !it.asleep }
        wait(1.minutes)
        expect("asleep at half past twelve") { it.asleep }
    }

    @Test
    fun changes() = scenario("a change works at once and makes nobody older") {
        start(species = "classic:child", at = "08:50") { full() }
        wait(10.minutes)
        expect("one day older") { it.age == 1 && !it.asleep }
        events.clear()
        repeat(3) {
            keepHours(ActivePeriods(period("12:00", "22:00"), period("12:00", "22:00")))
            expect("asleep in the dark") { it.asleep && !it.lightsOn }
            keepHours(ActivePeriods(period("08:00", "22:00"), period("08:00", "22:00")))
            expect("awake and no older") { !it.asleep && it.age == 1 && it.careMistakes == 0 }
        }
        assertEquals(setOf(EventName.Slept, EventName.Woke), events.map { it.name }.toSet())
        assertNotNull(submit(Action.SetActivePeriod(DayKind.WEEKDAYS, period("08:00", "12:00"), uuid())).refusal)
        submit(Action.NewEgg("ZED", uuid()))
        expect("the next pet keeps the hours") { it.activePeriods.weekend == period("08:00", "22:00") }
    }

    @Test
    fun nightEgg() = scenario("an egg started at night hatches in the morning") {
        start(at = "23:00")
        wait(9.hours + 59.minutes)
        expect { it.stage == Stage.EGG && it.evolutionTimer == 5 }
        assertEquals(0, events.size)
        wait(5.minutes)
        expect { it.stage == Stage.BABY }
    }

    @Test
    fun babyNight() = scenario("a baby sleeps from the end of the period to its start") {
        start(at = "22:00")
        wait(30.minutes)
        expect("asleep in the dark") { it.stage == Stage.BABY && it.asleep && !it.lightsOn }
        val evening = pet
        events.clear()
        wait(10.hours + 29.minutes)
        expect("nothing moved") { it.hunger == evening.hunger && it.napTimer == evening.napTimer && it.poops == evening.poops }
        assertEquals(0, events.size)
        wait(1.minutes)
        expect("awake and a day older") { !it.asleep && it.age == 1 }
        assertEquals(listOf("morning"), reasons())
        wait(16.minutes)
        expect("napping") { it.asleep }
        wait(5.minutes)
        expect("older after the nap") { !it.asleep && it.age == 2 }
    }

    @Test
    fun napAtTheEnd() = scenario("a nap cut by the night is finished in the morning") {
        start(at = "21:43")
        wait(47.minutes)
        expect { it.asleep && it.napLength in 1..4 && !it.lightsOn }
        val left = pet.napLength
        wait(10.hours + 30.minutes)
        expect { it.asleep }
        wait(left.minutes)
        expect { !it.asleep && it.age == 1 }
    }

    @Test
    fun morningCall() = scenario("a call left over from the evening starts again in full") {
        start(species = "classic:child", at = "19:50") { full().copy(hunger = 0, hungerTimer = 1) }
        wait(10.minutes)
        expect("the call is waiting") { it.asleep && it.careCall > 5 }
        act("classic:lights-off")
        wait(12.hours + 59.minutes)
        events.clear()
        wait(1.minutes)
        assertEquals(listOf(EventName.Woke, EventName.Called), events.map { it.name })
        assertEquals(listOf("morning"), reasons())
        wait(13.minutes)
        expect("the full time to answer") { it.careMistakes == 0 }
        wait(1.minutes)
        expect { it.careMistakes == 1 }
    }

    @Test
    fun calmMorning() = scenario("a contented pet wakes silently") {
        start(species = "classic:child", at = "19:59") { full() }
        wait(1.minutes)
        act("classic:lights-off")
        events.clear()
        wait(13.hours)
        assertEquals(listOf(EventName.Woke), events.map { it.name })
    }
}
