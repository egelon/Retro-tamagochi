package com.egelon.digitalpet.core.contract

import com.egelon.digitalpet.core.TestContent
import com.egelon.digitalpet.core.catalog.GameInput
import com.egelon.digitalpet.core.content.Content
import com.egelon.digitalpet.core.content.RulesetDef
import com.egelon.digitalpet.core.model.Action
import com.egelon.digitalpet.core.model.Now
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.Stage
import com.egelon.digitalpet.core.pixel.HomeView
import com.egelon.digitalpet.core.pixel.PixelFrame
import com.egelon.digitalpet.core.pixel.PreviewShot
import com.egelon.digitalpet.core.pixel.SceneRenderer
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class GoldenFrames {
    private val content = TestContent.content
    private val folder = File(System.getProperty("golden.dir"))
    private val update = System.getProperty("golden.update").toBoolean()

    private val sample: PetState = TestContent.simulation.start(Action.NewEgg("PIP", "golden"), Now(0, 0)).state

    private fun state(species: String): PetState {
        val pet = content.pet(species)
        val ruleset = content.rulesets.values.first { content.grows(it, pet) }.id
        return sample.copy(rulesetId = ruleset, species = species, stage = pet.def.stage, params = pet.def.params, hunger = 15, happy = 15)
    }

    @Test
    fun poses() = content.pets.values.forEach { pet ->
        val colors = content.screens.getValue(pet.def.screen).colors
        golden(
            "poses/${pet.id.replace(':', '-')}",
            pet.poses.flatMap { (name, pose) ->
                pose.frames.mapIndexed { index, sprite ->
                    "$name $index" to PixelFrame(sprite.width, sprite.height).apply { draw(sprite, 0, 0) }.toText(colors)
                }
            },
        )
    }

    @Test
    fun redrawnPoses() = content.redrawnPoses.forEach { (screen, pets) ->
        val colors = content.screens.getValue(screen).colors
        pets.filterValues { it.isNotEmpty() }.forEach { (id, poses) ->
            golden(
                "poses/${screen.replace(':', '-')}/${id.replace(':', '-')}",
                poses.flatMap { (name, pose) ->
                    pose.frames.mapIndexed { index, sprite ->
                        "$name $index" to PixelFrame(sprite.width, sprite.height).apply { draw(sprite, 0, 0) }.toText(colors)
                    }
                },
            )
        }
    }

    @Test
    fun scenes() = content.pets.values.filter { it.def.stage != Stage.EGG }.forEach { pet ->
        val renderer = SceneRenderer(content)
        val screen = content.screens.getValue(pet.def.screen)
        golden(
            "scenes/${pet.id.replace(':', '-')}",
            content.scenes.values.flatMap { scene ->
                listOf(1, 3, 5).map { sixth ->
                    val time = scene.lengthMs * sixth / 6
                    "${scene.id} $time" to renderer.frame(scene, pet.id, pet.id, time, screen.id).toText(screen.colors)
                }
            },
        )
    }

    @Test
    fun home() = content.rulesets.values.forEach { ruleset ->
        val view = HomeView(content)
        val child = state(ruleset.fallbacks.getValue(Stage.CHILD))
        val colors = content.screens.getValue(ruleset.screen).colors
        val states = mapOf(
            "egg" to state(ruleset.start),
            "awake" to child,
            "three poops" to child.copy(poops = 3),
            "eight poops" to child.copy(poops = 8),
            "sick" to child.copy(sick = true),
            "hungry" to child.copy(hunger = 0),
            "asleep" to child.copy(asleep = true),
            "asleep in the dark" to child.copy(asleep = true, lightsOn = false),
            "awake in the dark" to child.copy(lightsOn = false),
            "paused" to child.copy(pausedAtEpochMs = 0),
            "dead" to child.copy(stage = Stage.DEAD),
        )
        golden(
            if (ruleset.id == Content.DEFAULT_RULESET) "home" else "home-${ruleset.id.replace(':', '-')}",
            states.flatMap { (name, state) ->
                listOf(0L, 5_250L).map { time -> "$name $time" to view.picture(state, time).frame.toText(colors) } +
                    ("$name with bubble" to view.picture(state, 0, withBubble = true).frame.toText(colors))
            } + ("outline" to view.outline(child, colors - 1).toText(colors)),
        )
    }

    @Test
    fun previews() = content.rulesets.values.forEach { ruleset ->
        val colors = content.screens.getValue(ruleset.screen).colors
        golden(
            "previews/${ruleset.id.replace(':', '-')}",
            PreviewShot.entries.map { it.name to HomeView(content).preview(ruleset, it).toText(colors) },
        )
    }

    @Test
    fun games() = content.rulesets.values.forEach { ruleset -> content.games.keys.forEach { id -> game(ruleset, id) } }

    private fun game(ruleset: RulesetDef, id: String) {
        val colors = content.screens.getValue(ruleset.screen).colors
        val session = TestContent.simulation.startGame(id, state(ruleset.fallbacks.getValue(Stage.CHILD)))
        val frames = mutableListOf("start" to session.frame().toText(colors))
        session.input(GameInput.Tap(0, 0))
        repeat(20) { session.tick() }
        frames += "after a tap" to session.frame().toText(colors)
        val folder = if (ruleset.id == Content.DEFAULT_RULESET) "games" else "games/${ruleset.id.replace(':', '-')}"
        golden("$folder/${id.replace(':', '-')}", frames)
    }

    private fun golden(name: String, frames: List<Pair<String, String>>) {
        val actual = frames.joinToString("\n") { (title, text) -> "[$title]\n$text\n" }
        val file = folder.resolve("$name.txt")
        if (update) {
            file.parentFile.mkdirs()
            file.writeText(actual)
        }
        assertEquals("$name changed; run with -PupdateGolden=true if this is intended", file.readText(), actual)
    }
}
