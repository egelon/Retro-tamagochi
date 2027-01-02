package com.egelon.digitalpet.core.engine

import com.egelon.digitalpet.core.content.Content
import com.egelon.digitalpet.core.model.EventName
import com.egelon.digitalpet.core.model.PET_SCHEMA_VERSION
import com.egelon.digitalpet.core.model.PetEvent
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.SaveFile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class Migration(val fromVersion: Int, val migrate: (JsonObject) -> JsonObject)

class LoadedSave(val save: SaveFile, val events: List<PetEvent>)

class SaveCodec(private val content: Content, private val migrations: List<Migration> = MIGRATIONS) {
    fun encode(save: SaveFile): String = json.encodeToString(SaveFile.serializer(), save)

    fun encodeToTree(save: SaveFile): JsonObject = json.encodeToJsonElement(SaveFile.serializer(), save).jsonObject

    fun decode(text: String): LoadedSave = decode(json.parseToJsonElement(text).jsonObject)

    fun decode(saved: JsonObject): LoadedSave {
        val tree = migrated(saved, migrations)
        val save = json.decodeFromJsonElement(SaveFile.serializer(), tree)
        val pet = resolve(save.pet)
        val resolved = save.copy(
            pet = pet,
            sync = save.sync?.let { it.copy(basePet = resolve(it.basePet)) },
        )
        val lost = save.pet.species != pet.species && content.resolvePet(save.pet.species) == null
        val event = PetEvent(
            EventName.Refused, pet.lastProcessedEpochMs, pet.lifeId, pet.species,
            fromSpecies = save.pet.species, reason = PetSimulation.MISSING_CONTENT,
        )
        return LoadedSave(resolved, if (lost) listOf(event) else emptyList())
    }

    private fun resolve(state: PetState): PetState {
        val ruleset = content.rulesets[state.rulesetId] ?: content.ruleset(Content.DEFAULT_RULESET)
        val pet = content.resolvePet(state.species) ?: content.fallback(ruleset, state.stage)
        return state.copy(schemaVersion = PET_SCHEMA_VERSION, rulesetId = ruleset.id, species = pet.id)
    }

    companion object {
        val MIGRATIONS: List<Migration> = listOf(HoursToDistances)

        fun migrated(saved: JsonObject, migrations: List<Migration> = MIGRATIONS): JsonObject =
            migrations.sortedBy { it.fromVersion }.fold(saved) { tree, migration ->
                if (versionOf(tree) == migration.fromVersion) migration.migrate(tree) else tree
            }

        private fun versionOf(tree: JsonObject): Int =
            tree["pet"]?.jsonObject?.get("schemaVersion")?.jsonPrimitive?.int ?: PET_SCHEMA_VERSION

        val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            encodeDefaults = true
        }
    }
}
