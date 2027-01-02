package com.egelon.digitalpet.core.contract

import com.egelon.digitalpet.core.TestContent
import com.egelon.digitalpet.core.catalog.Catalog
import com.egelon.digitalpet.core.content.CareItem
import com.egelon.digitalpet.core.content.Content
import com.egelon.digitalpet.core.content.ContentLoader
import com.egelon.digitalpet.core.content.RulesetDef
import com.egelon.digitalpet.core.content.Validator
import com.egelon.digitalpet.core.engine.PetSimulation
import com.egelon.digitalpet.core.model.Stage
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
        val errors = errorsAfter("needs.json") { it.replaceFirst(Regex("\\{ \"type\": \"flag\"[^}]*\\}"), "{ \"type\": \"chance\", \"percent\": 5 }") }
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
        assertEquals(setOf("classic", "core", "pocket"), changed.packHashes.keys)
    }

    @Test
    fun redrawnSpritesMustMatchTheirOriginal() {
        val file = "props/pocket-color/heart.sprite"
        val errors = errorsAfter(file) { it.substringBefore("\n\n") }
        assertTrue(errors.toString(), errors.any { it.startsWith("$file $: needs the frames of the original at 2 times their size") })
        val stray = ContentLoader(TestContent.files + ("props/pocket-colour/heart.sprite" to "3")).loadWithProblems().problems
        assertEquals(listOf("props/pocket-colour/heart.sprite"), stray.map { it.file })
        listOf("pets/classic-child/pocket-color/sad.sprite", "icons/pocket-color/food.sprite").forEach { redraw ->
            assertTrue(redraw, errorsAfter(redraw) { "33\n33\n\n33\n33\n" }.any { "at 2 times their size" in it })
        }
        val unknown = ContentLoader(TestContent.files + ("pets/classic-child/pocket-color/fly.sprite" to "3")).loadWithProblems().problems
        assertEquals(listOf("pets/classic-child/pocket-color/fly.sprite"), unknown.map { it.file })
    }

    @Test
    fun aModeGrowsOnlyItsOwnFamily() {
        val content = TestContent.content
        fun modes(pet: String) = content.rulesets.values.filter { content.grows(it, content.pet(pet)) }.map { it.id }
        assertEquals(listOf("core:standard", "core:vivid"), modes("classic:adult-sage"))
        assertEquals(listOf("pocket:standard"), modes("pocket:adult"))
    }

    @Test
    fun everyClassicPetAndNeedIsRedrawnInColour() {
        val content = TestContent.content
        val poses = content.redrawnPoses.getValue("pocket:color")
        content.pets.values.filter { it.def.screen == "classic:lcd" }.forEach { assertEquals(it.id, it.poses.keys, poses[it.id]?.keys) }
        assertEquals(emptySet<String>(), content.needs.values.map { it.icon }.toSet() - content.redrawnIcons.getValue("pocket:color").keys)
    }

    @Test
    fun everyColourIsUsedAndFitsAFifteenBitHandheld() {
        val content = TestContent.content
        content.screens.values.filter { it.basedOn != null }.forEach { screen ->
            val channels = screen.palette.flatMap { listOf(it.substring(1, 3), it.substring(3, 5), it.substring(5, 7)) }
            assertTrue(channels.all { it.toInt(16) % 8 == 0 })
            val pets = content.pets.values.filter { it.def.screen == screen.id }.flatMap { it.poses.values }.flatMap { it.frames }
            val redrawn = content.redrawnPoses.getValue(screen.id).values.flatMap { it.values }.flatMap { it.frames } +
                content.redrawnIcons.getValue(screen.id).values +
                content.redrawnProps.getValue(screen.id).values.flatten() +
                content.redrawnGameSprites.getValue(screen.id).values.flatMap { it.values }.flatten()
            assertEquals((0 until screen.colors).toSet(), (pets + redrawn).flatMap { it.colors }.toSet())
        }
    }

    @Test
    fun theFlameGoesOutWhenAColourPetDies() {
        val content = TestContent.content
        val flame = setOf(4, 6)
        content.pets.values.filter { it.id.startsWith("pocket:") && it.def.stage != Stage.EGG }.forEach { pet ->
            assertTrue(pet.id, pet.liesInState)
            assertTrue(pet.id, pet.pose("dead").frames.none { frame -> frame.colors.any { it in flame } })
            assertTrue(pet.id, pet.pose("sad").frames.all { frame -> frame.colors.any { it in flame } })
        }
        val classic = content.pet("classic:child")
        assertEquals(classic.pose("sad"), classic.pose("dead"))
    }

    private fun errorsAfter(file: String, change: (String) -> String): List<String> {
        val original = TestContent.files.getValue(file)
        val changed = change(original)
        assertTrue("the edit must change $file", changed != original)
        val result = ContentLoader(TestContent.files + (file to changed)).loadWithProblems()
        return (result.problems + Validator(result.content).validate().errors).map { it.toString() }
    }
}
