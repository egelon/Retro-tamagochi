package com.egelon.digitalpet.core.saves

import com.egelon.digitalpet.core.TestContent
import com.egelon.digitalpet.core.engine.Migration
import com.egelon.digitalpet.core.engine.PetSimulation
import com.egelon.digitalpet.core.engine.SaveCodec
import com.egelon.digitalpet.core.engine.after
import com.egelon.digitalpet.core.model.Action
import com.egelon.digitalpet.core.model.ActivePeriods
import com.egelon.digitalpet.core.model.DAY_MS
import com.egelon.digitalpet.core.model.EventName
import com.egelon.digitalpet.core.model.Now
import com.egelon.digitalpet.core.model.PlayerRecord
import com.egelon.digitalpet.core.model.SaveFile
import java.io.File
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SaveFixtures {
    private val codec = SaveCodec(TestContent.content)
    private val fixtures = File(System.getProperty("saves.dir")).walkTopDown().filter { it.extension == "json" }.toList()

    private fun sample(): SaveFile {
        val step = TestContent.simulation.start(Action.NewEgg("PIP", "life"), Now(20_000 * DAY_MS, 0))
        return SaveFile(step.state, PlayerRecord().after(step))
    }

    @Test
    fun everyFixtureLoadsAndPlaysOn() {
        assertTrue("no fixtures found", fixtures.isNotEmpty())
        fixtures.forEach { file ->
            val loaded = codec.decode(file.readText())
            assertEquals("${file.path} names missing content", emptyList<Any>(), loaded.events)
            val pet = loaded.save.pet
            val later = TestContent.simulation.advanceTo(pet, Now(pet.lastProcessedEpochMs + DAY_MS, 0)).state
            assertEquals(pet.lastProcessedEpochMs + DAY_MS, later.lastProcessedEpochMs)
            assertTrue(loaded.save.record.lives.any { it.lifeId == pet.lifeId })
        }
    }

    @Test
    fun roundTrip() {
        val save = sample()
        assertEquals(save, codec.decode(codec.encode(save)).save)
    }

    @Test
    fun missingPetFallsBackByStage() {
        val gone = sample().let { it.copy(pet = it.pet.copy(species = "gone:pet")) }
        val loaded = codec.decode(codec.encode(gone))
        assertEquals("classic:egg", loaded.save.pet.species)
        assertEquals(EventName.Refused, loaded.events.single().name)
        assertEquals(PetSimulation.MISSING_CONTENT, loaded.events.single().reason)
    }

    @Test
    fun unknownKeysAndVariablesSurvive() {
        val text = codec.encode(sample().let { it.copy(pet = it.pet.copy(vars = mapOf("future" to 3))) })
        val tree = SaveCodec.json.parseToJsonElement(text).jsonObject
        val extended = JsonObject(tree + ("later" to JsonPrimitive(1))).toString()
        assertEquals(3, codec.decode(extended).save.pet.vars["future"])
    }

    @Test
    fun migrationsRunOnTheRawTree() {
        val rename = Migration(fromVersion = 0) { tree ->
            val pet = tree.getValue("pet").jsonObject
            JsonObject(tree + ("pet" to JsonObject(pet - "nick" + ("name" to pet.getValue("nick")) + ("schemaVersion" to JsonPrimitive(1)))))
        }
        val tree = SaveCodec.json.parseToJsonElement(codec.encode(sample())).jsonObject
        val pet = tree.getValue("pet").jsonObject
        val old = JsonObject(tree + ("pet" to JsonObject(pet - "name" + ("nick" to JsonPrimitive("OLD")) + ("schemaVersion" to JsonPrimitive(0)))))
        assertEquals("OLD", SaveCodec(TestContent.content, listOf(rename)).decode(old.toString()).save.pet.name)
    }

    @Test
    fun bedtimesBecomeDistances() {
        fun load(name: String) = codec.decode(fixtures.first { it.path.endsWith("v1/$name.json") }.readText()).save
        val paired = load("paired")
        listOf(paired.pet, requireNotNull(paired.sync).basePet).forEach { pet ->
            assertEquals(0 to 90, pet.params.wakesLater to pet.params.sleepsEarlier)
            assertEquals(ActivePeriods(), pet.activePeriods)
        }
        assertEquals(0 to 0, load("egg").pet.params.let { it.wakesLater to it.sleepsEarlier })
    }
}
