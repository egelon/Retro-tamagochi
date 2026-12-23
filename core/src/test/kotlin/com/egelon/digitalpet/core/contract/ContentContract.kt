package com.egelon.digitalpet.core.contract

import com.egelon.digitalpet.core.TestContent
import com.egelon.digitalpet.core.catalog.Catalog
import com.egelon.digitalpet.core.content.CareItem
import com.egelon.digitalpet.core.content.Content
import com.egelon.digitalpet.core.content.ContentLoader
import com.egelon.digitalpet.core.content.RulesetDef
import com.egelon.digitalpet.core.content.Validator
import com.egelon.digitalpet.core.engine.PetSimulation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentContract {
    @Test
    fun contentIsValid() {
        val report = Validator(TestContent.content).validate()
        report.warnings.forEach { println("warning: $it") }
        assertEquals(emptyList<Any>(), report.errors)
    }

    @Test
    fun everyMenuActivityIsReachable() {
        val content = TestContent.content
        val shown = content.careGroups(content.ruleset(Content.DEFAULT_RULESET)).flatMap { it.items }
        assertEquals(content.activities.keys, shown.filterIsInstance<CareItem.Activity>().map { it.def.id }.toSet())
        assertEquals(content.games.keys, shown.filterIsInstance<CareItem.Game>().map { it.def.id }.toSet())
    }

    @Test
    fun rulesetDifferencesAreReadable() {
        val standard = TestContent.content.ruleset(Content.DEFAULT_RULESET)
        TestContent.content.rulesets.values.filter { it.id != standard.id }.forEach { other ->
            println("${other.id} compared with ${standard.id}:")
            listOf<Pair<String, (RulesetDef) -> String>>(
                "minuteRules" to { it.minuteRules.toString() },
                "schedulerChecks" to { it.schedulerChecks.toString() },
                "globals" to { it.globals.toString() },
                "vars" to { it.vars.toString() },
                "start" to { it.start },
                "screen" to { it.screen },
                "fallbacks" to { it.fallbacks.toString() },
                "activities" to { it.activities.toString() },
                "games" to { it.games.toString() },
            ).filter { (_, read) -> read(standard) != read(other) }
                .forEach { (name, read) -> println("  $name: ${read(standard)} -> ${read(other)}") }
        }
    }

    @Test
    fun catalogIdsAreUnique() {
        listOf(
            Catalog.minuteRules, Catalog.schedulerChecks, Catalog.activities, Catalog.games,
            Catalog.conditions, Catalog.effects, Catalog.screenEffects,
        ).forEach { blocks -> assertEquals(blocks.size, blocks.map { it.id }.toSet().size) }
    }

    @Test
    fun typoIsReportedWithFileAndPath() {
        val file = "activities/classic-snack.json"
        val errors = errorsAfter(file) { it.replace("\"name\": \"happy\"", "\"name\": \"hapy\"") }
        assertTrue(errors.toString(), errors.any { it.startsWith("$file $.effects[1].name: unknown or read-only name \"hapy\"") })
    }

    @Test
    fun unknownKeyIsReported() {
        val file = "pets/classic-child/pet.json"
        val broken = TestContent.files + (file to TestContent.files.getValue(file).replace("\"replaces\"", "\"replaced\""))
        assertTrue(ContentLoader(broken).loadWithProblems().problems.any { it.file == file })
    }

    @Test
    fun chanceIsRejectedInNeeds() {
        val errors = errorsAfter("needs.json") { it.replaceFirst(Regex("\"when\": \\{[^}]*\\}"), "\"when\": { \"type\": \"chance\", \"percent\": 5 }") }
        assertTrue(errors.toString(), errors.any { "chance" in it })
    }

    @Test
    fun commentsAndTrailingCommasAreAccepted() {
        val file = "names.json"
        val text = "// a note\n{ \"names\": [\"PIP\",], }"
        assertEquals(listOf("PIP"), ContentLoader(TestContent.files + (file to text)).load().names)
    }

    @Test
    fun hashesFollowTheContent() {
        val changed = ContentLoader(TestContent.files + ("names.json" to "{ \"names\": [\"PIP\"] }")).load()
        assertTrue(changed.hash != TestContent.content.hash)
        assertEquals(TestContent.content.rulesetHashes, changed.rulesetHashes)
        assertEquals(setOf("classic", "core"), changed.packHashes.keys)
    }

    private fun errorsAfter(file: String, change: (String) -> String): List<String> {
        val original = TestContent.files.getValue(file)
        val changed = change(original)
        assertTrue("the edit must change $file", changed != original)
        val result = ContentLoader(TestContent.files + (file to changed)).loadWithProblems()
        return (result.problems + Validator(result.content).validate().errors).map { it.toString() }
    }
}
