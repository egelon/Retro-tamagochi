package com.egelon.digitalpet.shared.dev

import android.content.Context
import android.content.Intent
import com.egelon.digitalpet.core.content.ContentException
import com.egelon.digitalpet.core.lang.Stats
import com.egelon.digitalpet.core.model.Action
import com.egelon.digitalpet.core.model.DebugChange
import com.egelon.digitalpet.core.model.EventName
import com.egelon.digitalpet.core.model.Stage
import com.egelon.digitalpet.shared.AppGraph
import com.egelon.digitalpet.shared.GameContent
import com.egelon.digitalpet.shared.PetSnapshot
import com.egelon.digitalpet.shared.ui.retro.PixelRow
import com.egelon.digitalpet.shared.ui.retro.clockText
import java.util.UUID
import kotlin.random.Random
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException

class DevPanel(private val context: Context, private val graph: AppGraph) {
    val page = MutableStateFlow<DevPage>(DevPage.Main)
    val message = MutableStateFlow("")
    private val clock get() = graph.clock as WarpClock

    fun title(snapshot: PetSnapshot): String =
        "${clockText(graph.clock.now(), fullDay = true)} x${clock.speed} ${snapshot.pet?.stage ?: "-"}"

    fun rows(game: GameContent, snapshot: PetSnapshot): List<PixelRow> = when (val shown = page.value) {
        DevPage.Main -> main(snapshot)
        DevPage.Values -> values(game, snapshot)
        is DevPage.Value -> value(shown, snapshot)
        DevPage.Species -> game.content.pets.keys.map { pick(it, DebugChange.SetSpecies(it)) }
        DevPage.Stages -> Stage.entries.map { pick(it.name, DebugChange.SetStage(it)) }
        DevPage.Rulesets -> game.content.rulesets.keys.map { pick(it, DebugChange.SetRuleset(it)) }
        DevPage.Events -> EventName.entries.map { pick(it.name, DebugChange.Raise(it)) }
    }

    fun back(): Boolean {
        val next = when (page.value) {
            DevPage.Main -> return false
            is DevPage.Value -> DevPage.Values
            else -> DevPage.Main
        }
        page.value = next
        return true
    }

    private fun main(snapshot: PetSnapshot): List<PixelRow> = listOf(
        PixelRow("Speed", value = "x${clock.speed}") { run(nextSpeed()) },
        PixelRow("Skip to next event") { skip(snapshot) },
        PixelRow("System time") { launch { graph.clock.reset() } },
        PixelRow("Values") { page.value = DevPage.Values },
        PixelRow("Pet", value = snapshot.pet?.species) { page.value = DevPage.Species },
        PixelRow("Stage", value = snapshot.pet?.stage?.name) { page.value = DevPage.Stages },
        PixelRow("Rules", value = snapshot.pet?.rulesetId) { page.value = DevPage.Rulesets },
        PixelRow("Raise event") { page.value = DevPage.Events },
        PixelRow("New seed", value = snapshot.pet?.rngSeed?.toString(HEX)) { edit(DebugChange.SetSeed(Random.nextLong())) },
        PixelRow("Reload content") { reload() },
        PixelRow("Export save") { export() },
        PixelRow("Import save") { import() },
    )

    private fun values(game: GameContent, snapshot: PetSnapshot): List<PixelRow> {
        val pet = snapshot.pet ?: return emptyList()
        val vars = game.content.ruleset(pet.rulesetId).vars.keys
        return (Stats.stats.keys + Stats.flags.filterValues { it.set != null }.keys + vars).map { name ->
            PixelRow(name, value = read(name, snapshot).toString()) { page.value = DevPage.Value(name) }
        }
    }

    private fun value(shown: DevPage.Value, snapshot: PetSnapshot): List<PixelRow> {
        val current = read(shown.name, snapshot)
        return STEPS.map { step ->
            PixelRow("%+d".format(step), value = "${shown.name} $current") {
                edit(DebugChange.SetValue(shown.name, current + step))
            }
        }
    }

    private fun read(name: String, snapshot: PetSnapshot): Int {
        val pet = snapshot.pet ?: return 0
        return Stats.stats[name]?.get?.invoke(pet)
            ?: Stats.flags[name]?.let { if (it.get(pet)) 1 else 0 }
            ?: pet.vars[name] ?: 0
    }

    private fun pick(label: String, change: DebugChange) = PixelRow(label) {
        edit(change)
        page.value = DevPage.Main
    }

    private fun nextSpeed(): Int = WarpClock.SPEEDS[(WarpClock.SPEEDS.indexOf(clock.speed) + 1) % WarpClock.SPEEDS.size]

    private fun run(speed: Int) = launch {
        clock.run(speed)
        graph.repository.markWarped()
    }

    private fun skip(snapshot: PetSnapshot) = launch {
        val pet = snapshot.pet ?: return@launch
        clock.skipTo(graph.content().simulation.nextEventAt(pet, graph.clock.now()))
        graph.repository.markWarped()
        graph.repository.refresh()
    }

    private fun edit(change: DebugChange) = launch {
        graph.repository.submit(Action.Debug(change, UUID.randomUUID().toString()))
    }

    private fun reload() = launch {
        message.value = try {
            graph.reload()
            graph.repository.refresh()
            "Reloaded"
        } catch (error: ContentException) {
            error.problems.first().toString()
        }
    }

    private fun export() = launch {
        val save = graph.repository.exportSave() ?: return@launch
        val file = context.filesDir.resolve(EXPORT).apply { writeText(save) }
        message.value = file.path
        val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, save)
        if (share.resolveActivity(context.packageManager) != null) {
            context.startActivity(Intent.createChooser(share, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun import() = launch {
        val file = context.filesDir.resolve(IMPORT)
        message.value = try {
            if (file.exists()) {
                graph.repository.importSave(file.readText())
                "Imported"
            } else {
                "Missing ${file.path}"
            }
        } catch (error: SerializationException) {
            error.message.orEmpty().lineSequence().first()
        }
    }

    private fun launch(work: suspend () -> Unit) {
        graph.scope.launch { work() }
    }

    private companion object {
        const val EXPORT = "save-export.json"
        const val IMPORT = "save-import.json"
        const val HEX = 16
        val STEPS = listOf(1, -1, 10, -10, 100, -100)
    }
}

sealed interface DevPage {
    data object Main : DevPage
    data object Values : DevPage
    data class Value(val name: String) : DevPage
    data object Species : DevPage
    data object Stages : DevPage
    data object Rulesets : DevPage
    data object Events : DevPage
}
