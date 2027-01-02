package com.egelon.digitalpet.shared.ui

import com.egelon.digitalpet.core.content.CareGroup
import com.egelon.digitalpet.core.content.CareItem
import com.egelon.digitalpet.core.content.NeedDef
import com.egelon.digitalpet.core.model.ActivePeriod
import com.egelon.digitalpet.core.model.ActivePeriods
import com.egelon.digitalpet.core.model.DayKind
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.Stage
import com.egelon.digitalpet.shared.HomeLayoutKind
import com.egelon.digitalpet.shared.ui.retro.PixelRow
import com.egelon.digitalpet.shared.ui.retro.StripItem

class PetMenu(private val model: PetViewModel, private val navigator: Navigator) {
    fun items(ui: PetUi): List<StripItem> {
        val groups = groups(ui).map { StripItem(it.name, it.icon, ui.game.text("group:${it.name}")) { use(it) } }
        return groups + listOf(
            StripItem(STATUS, "status", ui.game.text("ui:status")) { navigator.open(Route.Status) },
            StripItem(SETTINGS, "settings", ui.game.text("ui:settings")) { navigator.open(Route.Settings) },
        )
    }

    fun rows(ui: PetUi): List<PixelRow> = items(ui).map { PixelRow(it.label, it.icon, onClick = it.onUse) }

    fun choices(ui: PetUi, group: String): List<PixelRow> =
        groups(ui).firstOrNull { it.name == group }?.items.orEmpty().map { row(ui, it) }

    fun answers(ui: PetUi, need: String): List<PixelRow> =
        ui.game.content.needs[need]?.quickActions.orEmpty().map { id ->
            PixelRow(ui.game.text(id), ui.game.content.activities[id]?.menu?.icon) { care(id) }
        }

    fun answer(ui: PetUi, need: Pair<String, NeedDef>) {
        val (name, def) = need
        val screen = def.open
        when {
            screen != null -> open(ui, screen)
            def.quickActions.size == 1 -> care(def.quickActions.first())
            else -> navigator.open(Route.Answers(name))
        }
    }

    fun open(ui: PetUi, screen: String) {
        groups(ui).firstOrNull { it.name == screen }?.let(::use)
    }

    fun groupOf(ui: PetUi, need: NeedDef): String? {
        val activity = need.quickActions.firstOrNull() ?: return need.open
        return ui.game.content.activities[activity]?.menu?.group
    }

    fun settings(ui: PetUi, hours: (ActivePeriod) -> String): List<PixelRow> {
        val game = ui.game
        val preferences = ui.preferences
        val layout = when (preferences.homeLayout) {
            HomeLayoutKind.STRIP -> "ui:layout-strip"
            HomeLayoutKind.PET_FIRST -> "ui:layout-pet-first"
        }
        return listOfNotNull(
            PixelRow(game.text("ui:home-layout"), value = game.text(layout)) {
                model.change { it.copy(homeLayout = HomeLayoutKind.entries.first { kind -> kind != it.homeLayout }) }
            }.takeIf { model.isWatch },
            PixelRow(game.text("ui:calls"), value = onOff(ui, ui.canCall)) {
                if (ui.canCall) {
                    model.openCallSettings()
                } else {
                    navigator.home()
                    model.change { it.copy(callsDeclined = false) }
                }
            },
            PixelRow(game.text("ui:active-period"), value = hours(periods(ui).on(ui.snapshot.now))) {
                navigator.open(Route.ActiveHours)
            },
            PixelRow(game.text("ui:sound"), value = onOff(ui, ui.soundOn)) {
                model.change { it.copy(sound = !ui.soundOn) }
            },
            PixelRow(game.text("ui:haptics"), value = onOff(ui, preferences.haptics)) {
                model.change { it.copy(haptics = !it.haptics) }
            },
            PixelRow(game.text("ui:screen-look"), value = game.text(look(ui))) { navigator.open(Route.Looks) },
            PixelRow(game.text("ui:large-pixels"), value = onOff(ui, preferences.largePixels)) {
                model.change { it.copy(largePixels = !it.largePixels) }
            },
            PixelRow(game.text("ui:new-egg")) { navigator.open(Route.ConfirmNewEgg) },
            PixelRow(game.text("ui:more")) { navigator.open(Route.More) },
        )
    }

    fun activeHours(ui: PetUi, hours: (ActivePeriod) -> String): List<PixelRow> = DayKind.entries.map { days ->
        val label = when (days) {
            DayKind.WEEKDAYS -> "ui:weekdays"
            DayKind.WEEKEND -> "ui:weekend"
        }
        PixelRow(ui.game.text(label), value = hours(periods(ui)[days])) { navigator.open(Route.AwakeFrom(days)) }
    }

    fun periods(ui: PetUi): ActivePeriods = ui.snapshot.pet?.activePeriods ?: ActivePeriods()

    fun looks(ui: PetUi): List<PixelRow> = ui.game.content.looks.keys.map { id ->
        PixelRow(ui.game.text(id), "check".takeIf { id == look(ui) }) {
            model.change { it.copy(look = id) }
            navigator.back()
        }
    }

    fun more(ui: PetUi): List<PixelRow> = listOf(
        PixelRow(ui.game.text("ui:pause")) { navigator.open(Route.ConfirmPause) },
    )

    fun kinds(ui: PetUi): List<PixelRow> = ui.game.content.rulesets.values.groupBy { it.screen }.map { (screen, pets) ->
        PixelRow(ui.game.text(screen)) {
            navigator.open(pets.singleOrNull()?.let { Route.PickName(it.id) } ?: Route.PickPet(screen))
        }
    }

    fun names(ui: PetUi, rulesetId: String): List<PixelRow> = ui.game.content.names.map { name ->
        PixelRow(name) {
            navigator.home()
            model.newEgg(rulesetId, name)
        }
    }

    fun canPause(pet: PetState?): Boolean = pet != null && !pet.isPaused && pet.stage != Stage.DEAD

    private fun groups(ui: PetUi): List<CareGroup> {
        val content = ui.game.content
        val ruleset = ui.snapshot.pet?.rulesetId ?: return emptyList()
        return content.careGroups(content.ruleset(ruleset))
    }

    private fun use(group: CareGroup) {
        group.items.singleOrNull()?.let(::act) ?: navigator.open(Route.Choice(group.name))
    }

    private fun row(ui: PetUi, item: CareItem): PixelRow = PixelRow(ui.game.text(idOf(item)), item.icon) { act(item) }

    private fun idOf(item: CareItem): String = when (item) {
        is CareItem.Activity -> item.def.id
        is CareItem.Game -> item.def.id
    }

    private fun act(item: CareItem) = when (item) {
        is CareItem.Activity -> care(item.def.id)
        is CareItem.Game -> play(item.def.id)
    }

    private fun care(activityId: String) {
        navigator.home()
        model.care(activityId)
    }

    private fun play(gameId: String) {
        navigator.home()
        model.play(gameId) { navigator.open(Route.Play(gameId)) }
    }

    private fun look(ui: PetUi): String =
        ui.game.look(ui.game.screenOf(ui.snapshot.pet), ui.preferences.look).id

    private fun onOff(ui: PetUi, on: Boolean): String = ui.game.text(if (on) "ui:on" else "ui:off")

    companion object {
        const val STATUS = "status"
        const val SETTINGS = "settings"
    }
}
