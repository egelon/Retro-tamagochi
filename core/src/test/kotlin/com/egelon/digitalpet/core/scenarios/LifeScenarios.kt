package com.egelon.digitalpet.core.scenarios

import com.egelon.digitalpet.core.TestContent
import com.egelon.digitalpet.core.model.Action
import com.egelon.digitalpet.core.model.DebugChange
import com.egelon.digitalpet.core.model.Ending
import com.egelon.digitalpet.core.model.EventName
import com.egelon.digitalpet.core.model.MINUTE_MS
import com.egelon.digitalpet.core.model.Stage
import com.egelon.digitalpet.core.model.heartsOf
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class LifeScenarios {
    @Test
    fun untouchedEgg() = scenario("an untouched egg hatches, evolves sick and dies as a child") {
        start(at = "10:00")
        wait(5.minutes)
        expect("hatched") { it.stage == Stage.BABY }
        expect("the newborn is hungry") { it.hunger == 0 && it.careCall != 0 }
        assertEquals(1, count(EventName.Hatched))
        wait(15.minutes)
        assertEquals(1, count(EventName.Pooped))
        wait(25.minutes)
        expect("naps at 10:45") { it.asleep }
        wait(5.minutes)
        expect("wakes at 10:50 one day older") { !it.asleep && it.age == 1 }
        wait(5.minutes)
        expect("sick at 10:55") { it.sick }
        wait(15.minutes)
        expect("still sick as a child") { it.stage == Stage.CHILD && it.sick && it.sicknessesThisStage == 0 }
        wait(330.minutes)
        expect("alive at 16:40") { it.stage == Stage.CHILD }
        wait(15.minutes)
        expect("dead before 16:55") { it.stage == Stage.DEAD }
    }

    @Test
    fun neglectedChild() = scenario("a neglected child dies after 720 awake minutes") {
        start(species = "classic:child", at = "09:00") { copy(sickCounter = 9000) }
        wait(11.hours)
        expect("asleep, not dead") { it.asleep }
        wait(13.hours + 59.minutes)
        expect("alive") { it.stage == Stage.CHILD }
        wait(2.minutes)
        expect("dead") { it.stage == Stage.DEAD }
    }

    @Test
    fun lightsLeftOn() = scenario("lights left on for 30 minutes are a care mistake") {
        start(species = "classic:child", at = "19:59") { full() }
        wait(1.minutes)
        expect("asleep") { it.asleep && it.careMistakes == 0 }
        wait(29.minutes)
        expect("not yet") { it.careMistakes == 0 }
        wait(1.minutes)
        expect("one mistake") { it.careMistakes == 1 }
        wait(3.hours)
        expect("only one a night") { it.careMistakes == 1 }
    }

    @Test
    fun lightsTurnedOff() = scenario("turning the lights off avoids the mistake") {
        start(species = "classic:child", at = "19:59") { full() }
        wait(1.minutes)
        act("classic:lights-off")
        wait(5.hours)
        expect { it.careMistakes == 0 && !it.lightsOn }
        wait(8.hours)
        expect("wakes with the lights on") { !it.asleep && it.lightsOn && it.age == 1 }
    }

    @Test
    fun heartDrain() = scenario("a full meter drains 15, 11, 7, 3, 0 and calls on the fourth expiry") {
        start(species = "classic:child", at = "09:00") { full().copy(happy = 15, happyTimer = 9000) }
        val seen = mutableListOf<Int>()
        repeat(4) {
            wait(50.minutes)
            seen += pet.hunger
        }
        assertEquals(listOf(11, 7, 3, 0), seen)
        assertEquals(1, events.count { it.name == EventName.Called && it.reason == "hunger" })
    }

    @Test
    fun emptyMeter() = scenario("a meter that runs empty calls at once, and the care mistake still counts from the next expiry") {
        start(species = "classic:child", at = "09:00") { full().copy(hunger = 4, hungerTimer = 1, happyTimer = 9000) }
        wait(1.minutes)
        expect("empty, without a deadline yet") { it.hunger == 0 && it.careCall == 0 }
        assertEquals(1, events.count { it.name == EventName.Called && it.reason == "hunger" })
        wait(50.minutes)
        expect("the deadline starts") { it.careCall > 0 && it.careMistakes == 0 }
        assertEquals(2, events.count { it.name == EventName.Called && it.reason == "hunger" })
    }

    @Test
    fun missedCall() = scenario("a call missed for 14 minutes is a care mistake") {
        start(species = "classic:child", at = "09:00") { full().copy(hunger = 0, hungerTimer = 1) }
        wait(1.minutes)
        wait(13.minutes)
        expect { it.careMistakes == 0 }
        wait(1.minutes)
        expect { it.careMistakes == 1 }
    }

    @Test
    fun answeredCall() = scenario("a meal within the window answers the call") {
        start(species = "classic:child", at = "09:00") { full().copy(hunger = 0, hungerTimer = 1) }
        wait(10.minutes)
        act("classic:meal")
        wait(20.minutes)
        expect { it.careMistakes == 0 && it.hunger == 4 }
    }

    @Test
    fun medicine() = scenario("a sick child needs two doses") {
        start(species = "classic:child", at = "09:00") { full().copy(sickCounter = 1) }
        assertEquals(nowMs + 60_000, TestContent.simulation.nextEventAt(pet, now))
        wait(1.minutes)
        expect { it.sick }
        assertEquals(listOf("sick"), events.map { it.reason })
        assertNotNull(act("classic:meal").refusal)
        act("classic:medicine")
        expect { it.sick }
        act("classic:medicine")
        expect { !it.sick && it.sickCounter == 990 }
        assertNotNull(act("classic:medicine").refusal)
    }

    @Test
    fun poopSickness() = scenario("eight poops make the pet sick") {
        start(species = "classic:child", at = "09:00") { full().copy(poops = 7, poopTimer = 1) }
        wait(1.minutes)
        expect { it.poops == 8 && it.sick }
        act("classic:flush")
        expect { it.poops == 0 }
    }

    @Test
    fun discipline() = scenario("a scolded child reaches full discipline and stops misbehaving") {
        start(species = "classic:child", at = "09:00") { full() }
        waitEachMinute(50.hours) { perfectCare() }
        expect { it.disciplineMistakes == 0 && it.careMistakes == 0 }
        expect("grew into the best teen") { it.species == "classic:teen" }
    }

    @Test
    fun perfectLife() = scenario("a perfectly raised pet becomes the best adult and lays an egg") {
        start(at = "10:00")
        repeat(80) {
            if (pet.stage != Stage.DEAD) waitEachMinute(1.days) { perfectCare() }
        }
        assertEquals(
            listOf("classic:baby", "classic:child", "classic:teen", "classic:adult"),
            events.filter { it.name == EventName.Hatched || it.name == EventName.Evolved }.map { it.species },
        )
        expect("died of old age") { it.stage == Stage.DEAD && it.laidEgg }
        val parent = pet.lifeId
        submit(Action.NewEgg("KIP", uuid()))
        expect("the child hatches from the laid egg") { it.parentLifeId == parent && it.stage == Stage.EGG }
        assertEquals(listOf(1, 2), record.lives.map { it.generation })
        assertEquals(Ending.DIED, record.lives.first().ending)
        assertEquals(1, record.petsRaised)
        assertEquals(record.lives.first().ageDays, record.bestAgeDays)
    }

    @Test
    fun oldAge() = scenario("intervals shrink at each wake-up in old age") {
        start(species = "classic:adult", at = "21:59") { full().copy(evolutionTimer = 0) }
        val seen = mutableListOf<Pair<Int, Int>>()
        repeat(3) { night ->
            wait(1.minutes)
            act("classic:lights-off")
            wait(11.hours)
            seen += pet.params.hungerInterval to pet.params.happyInterval
            pet.let { start(species = "classic:adult", at = "21:59", day = night + 1) { it.copy(lastProcessedEpochMs = lastProcessedEpochMs, hunger = 15, happy = 15, neglect = 0) } }
        }
        assertEquals(listOf(61 to 69, 46 to 52, 35 to 39), seen)
    }

    @Test
    fun release() = scenario("a new egg releases a living pet") {
        start(species = "classic:child", at = "09:00") { full().copy(age = 4) }
        wait(1.minutes)
        submit(Action.NewEgg("ZED", uuid()))
        expect { it.stage == Stage.EGG && it.parentLifeId == null && it.name == "ZED" }
        assertEquals(Ending.RELEASED, record.lives.first().ending)
        assertEquals(4, record.bestAgeDays)
        assertEquals(1, record.lives.last().generation)
    }

    @Test
    fun pause() = scenario("a paused pet stands still") {
        start(species = "classic:child", at = "09:00") { full() }
        submit(Action.Pause(uuid()))
        val paused = pet
        wait(6.days)
        expect { it.copy(lastProcessedEpochMs = 0) == paused.copy(lastProcessedEpochMs = 0) }
        assertNotNull(act("classic:meal").refusal)
        wait(11.hours + 30.minutes)
        submit(Action.Resume(uuid()))
        wait(1.minutes)
        expect("falls asleep at once in the evening") { it.asleep }
    }

    @Test
    fun stroke() = scenario("stroking helps once per cooldown") {
        start(species = "classic:child", at = "09:00") { full().copy(happy = 5) }
        act("classic:stroke")
        act("classic:stroke")
        expect { it.happy == 6 }
        wait(61.minutes)
        val before = pet.happy
        act("classic:stroke")
        expect { it.happy == before + 1 }
    }

    @Test
    fun games() = scenario("a won game makes the pet happy and lighter") {
        start(species = "classic:child", at = "09:00") { full().copy(happy = 3, weight = 20) }
        play("classic:left-right", score = 3)
        expect { it.happy == 7 && it.weight == 19 && it.vars["gamesWon"] == 1 }
        play("classic:higher-lower", score = 2)
        expect { it.happy == 7 && it.weight == 18 && it.vars["gamesWon"] == 1 }
    }

    @Test
    fun nextEvent() = scenario("the wake-up is the time of the next event") {
        start(at = "10:00")
        val next = TestContent.simulation.nextEventAt(pet, now)
        assertEquals(nowMs + 5 * MINUTE_MS, next)
        wait(4.minutes)
        assertEquals(0, events.size)
        wait(1.minutes)
        assertEquals(EventName.Hatched, events.first().name)
    }

    @Test
    fun `a snack cheers up and takes the edge off hunger, but never fills the pet`() = scenario("snack") {
        start(species = "classic:child", at = "12:00") { full().copy(hunger = 0, happy = 4) }
        act("classic:snack")
        expect("one heart of hunger and one more of happiness") { heartsOf(it.hunger) == 1 && heartsOf(it.happy) == 2 }
        val weight = pet.weight
        repeat(3) { act("classic:snack") }
        expect("only happiness and weight keep growing") { heartsOf(it.hunger) == 1 && it.happy == 15 && it.weight == weight + 6 }
        wait(1.minutes)
        expect("four snacks are still fine") { !it.sick }
        act("classic:meal")
        expect("a meal fills further") { heartsOf(it.hunger) == 2 }
    }

    @Test
    fun `a fifth snack within the hour makes the pet sick, and medicine helps`() = scenario("too many snacks") {
        start(species = "classic:child", at = "12:00") { full() }
        repeat(4) { act("classic:snack") }
        wait(30.minutes)
        expect("not yet") { !it.sick }
        act("classic:snack")
        wait(1.minutes)
        expect("sick from snacks") { it.sick && it.dosesLeft > 0 }
        assertEquals(1, events.count { it.name == EventName.Called && it.reason == "sick" })
        repeat(pet.dosesLeft) { act("classic:medicine") }
        act("classic:snack")
        wait(1.minutes)
        expect("cured, and one snack is fine again") { !it.sick }
    }

    @Test
    fun `a snack an hour never makes the pet sick`() = scenario("steady snacks") {
        start(species = "classic:child", at = "10:00") { full() }
        repeat(8) {
            act("classic:snack")
            act("classic:flush")
            wait(60.minutes)
        }
        expect("healthy") { !it.sick }
    }

    @Test
    fun `a save from before snacks were counted still works`() = scenario("old save") {
        start(species = "classic:child", at = "12:00") { full().let { it.copy(vars = it.vars - "snackLoad") } }
        repeat(5) { act("classic:snack") }
        wait(1.minutes)
        expect("sick from snacks") { it.sick }
    }

    @Test
    fun `a snack answers the call of an empty stomach`() = scenario("snack call") {
        start(species = "classic:child", at = "12:00") { full().copy(hunger = 3, hungerTimer = 1) }
        wait(2.minutes)
        expect("it calls") { it.careCall > 0 && it.hunger == 0 }
        act("classic:snack")
        expect("the call is answered") { it.careCall == 0 }
    }

    @Test
    fun `a colour egg hatches into its own line and grows by its care`() {
        fun grownUp(mistakes: Int): String {
            lateinit var species: String
            scenario("colour, $mistakes mistakes") {
                start(species = "classic:teen", at = "12:00")
                submit(Action.NewEgg("LEO", uuid(), "pocket:standard"))
                expect("a colour egg") { it.species == "pocket:egg" && it.rulesetId == "pocket:standard" }
                val line = mutableListOf(pet.species)
                while (pet.stage != Stage.ADULT) {
                    wait(1.minutes)
                    perfectCare()
                    if (pet.stage == Stage.TEEN && mistakes > 0) submit(Action.Debug(DebugChange.SetValue("careMistakes", mistakes), uuid()))
                    if (pet.species != line.last()) line += pet.species
                }
                assertEquals(listOf("pocket:egg", "pocket:baby", "pocket:child", "pocket:teen"), line.dropLast(1))
                submit(Action.NewEgg("KIP", uuid()))
                expect("the next egg is of the same kind") { it.species == "pocket:egg" }
                species = line.last()
            }
            return species
        }
        assertEquals(listOf("pocket:adult", "pocket:adult-thorn"), listOf(grownUp(0), grownUp(3)))
    }
}
