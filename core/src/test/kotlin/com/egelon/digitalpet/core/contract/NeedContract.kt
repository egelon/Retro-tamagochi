package com.egelon.digitalpet.core.contract

import com.egelon.digitalpet.core.TestContent
import com.egelon.digitalpet.core.model.Action
import com.egelon.digitalpet.core.model.Now
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.Stage
import org.junit.Assert.assertEquals
import org.junit.Test

class NeedContract {
    private val simulation = TestContent.simulation
    private val now = Now(epochMs = 1_767_261_600_000, utcOffsetMinutes = 0)

    @Test
    fun `the pet accepts whatever its bubble offers`() {
        val refused = everyMood().flatMap { pet ->
            val (name, need) = simulation.activeNeeds(pet, now).firstOrNull() ?: return@flatMap emptyList()
            val offers = need.quickActions.map { Action.Do(it, "care") } +
                TestContent.content.games.keys.filter { need.open == "games" }.map { Action.StartGame(it, "play") }
            offers.filter { simulation.apply(pet, it, now).refusal != null }.map { "$name: $it refused, ${moodOf(pet)}" }
        }
        assertEquals(emptyList<String>(), refused.distinct())
    }

    @Test
    fun `sickness and misbehaving are shown before hunger`() {
        val hungry = pet().copy(hunger = 0, happy = 0, poops = 2)
        assertEquals("sick", leading(hungry.copy(sick = true, dosesLeft = 2, disciplineCall = 1)))
        assertEquals("misbehaving", leading(hungry.copy(disciplineCall = 1)))
        assertEquals("hungry", leading(hungry))
    }

    @Test
    fun `a sleeping pet asks only for the lights`() {
        val asleep = pet().copy(hunger = 0, happy = 0, poops = 2, sick = true, dosesLeft = 2, asleep = true)
        assertEquals(listOf("lights"), simulation.activeNeeds(asleep, now).map { it.first })
        assertEquals(emptyList<String>(), simulation.activeNeeds(asleep.copy(lightsOn = false), now).map { it.first })
    }

    private fun leading(pet: PetState) = simulation.activeNeeds(pet, now).first().first

    private fun pet(species: String = "classic:child", stage: Stage = Stage.CHILD): PetState =
        simulation.start(Action.NewEgg("PIP", "egg"), now).state.copy(
            species = species, stage = stage, hunger = 9, happy = 9, sickCounter = 500, asleep = false, lightsOn = true,
        )

    private fun everyMood(): List<PetState> {
        val yesNo = listOf(false, true)
        val moods = yesNo.flatMap { sick -> yesNo.flatMap { asleep -> yesNo.flatMap { lights -> yesNo.map { bad -> listOf(sick, asleep, lights, bad) } } } }
        return TestContent.content.pets.values.filter { it.def.stage != Stage.EGG }.flatMap { species ->
            moods.flatMap { (sick, asleep, lights, bad) ->
                listOf(0, 9).flatMap { hunger ->
                    listOf(0, 9).flatMap { happy ->
                        listOf(0, 2).map { poops ->
                            pet(species.def.id, species.def.stage).copy(
                                sick = sick, dosesLeft = if (sick) 2 else 0, asleep = asleep, lightsOn = lights,
                                disciplineCall = if (bad) 1 else 0, hunger = hunger, happy = happy, poops = poops,
                            )
                        }
                    }
                }
            }
        }
    }

    private fun moodOf(pet: PetState) = "sick=${pet.sick} asleep=${pet.asleep} misbehaving=${pet.isMisbehaving}"
}
