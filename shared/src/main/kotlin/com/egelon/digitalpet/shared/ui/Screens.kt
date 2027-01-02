package com.egelon.digitalpet.shared.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.egelon.digitalpet.core.model.HEARTS
import com.egelon.digitalpet.core.model.ActivePeriod
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.Stage
import com.egelon.digitalpet.core.model.heartsOf
import com.egelon.digitalpet.shared.GameContent
import com.egelon.digitalpet.shared.appGraph
import com.egelon.digitalpet.shared.sync.SyncNotice
import com.egelon.digitalpet.shared.ui.retro.LocalRetro
import com.egelon.digitalpet.shared.ui.retro.PixelBlocks
import com.egelon.digitalpet.shared.ui.retro.PixelDialog
import com.egelon.digitalpet.shared.ui.retro.PixelHearts
import com.egelon.digitalpet.shared.ui.retro.PixelList
import com.egelon.digitalpet.shared.ui.retro.PixelRow
import com.egelon.digitalpet.shared.ui.retro.PixelStepper
import com.egelon.digitalpet.shared.ui.retro.PixelText
import com.egelon.digitalpet.shared.ui.retro.isFullDay
import com.egelon.digitalpet.shared.ui.retro.pixels
import com.egelon.digitalpet.shared.ui.retro.timeText

private val NO_PADDING = PaddingValues(0.dp)

@Composable
fun MenuScreen(
    route: Route,
    ui: PetUi,
    model: PetViewModel,
    navigator: Navigator,
    list: LazyListState,
    modifier: Modifier = Modifier,
    padding: PaddingValues = NO_PADDING,
) {
    val menu = remember(model, navigator) { PetMenu(model, navigator) }
    val game = ui.game

    @Composable
    fun show(rows: List<PixelRow>, title: String) = PixelList(rows, modifier, title, state = list, padding = padding)

    when (route) {
        Route.Care -> show(menu.rows(ui), game.text("ui:care"))
        is Route.Choice -> show(menu.choices(ui, route.group), game.text("group:${route.group}"))
        is Route.Answers -> show(menu.answers(ui, route.need), game.text("need:${route.need}"))
        Route.Settings -> show(menu.settings(ui, hoursFormat(game)), game.text("ui:settings"))
        Route.ActiveHours -> show(menu.activeHours(ui, hoursFormat(game)), game.text("ui:active-period"))
        is Route.AwakeFrom -> {
            val start = menu.periods(ui)[route.days]
            var from by rememberSaveable { mutableIntStateOf(start.from) }
            TimeStep(game, "ui:awake-from", from, modifier, onMove = { from = start.startingAt(from + it).from }) {
                navigator.open(Route.AsleepBy(route.days, from))
            }
        }
        is Route.AsleepBy -> {
            val start = menu.periods(ui)[route.days].startingAt(route.from)
            var to by rememberSaveable { mutableIntStateOf(start.to) }
            val period = ActivePeriod(route.from, to)
            TimeStep(game, "ui:asleep-by", to, modifier, onMove = { to = period.lengthenedBy(it).to }) {
                navigator.back()
                navigator.back()
                model.setActivePeriod(route.days, period)
            }
        }
        Route.Looks -> show(menu.looks(ui), game.text("ui:screen-look"))
        Route.More -> show(menu.more(ui).filter { menu.canPause(ui.snapshot.pet) }, game.text("ui:more"))
        Route.PickKind -> show(menu.kinds(ui), game.text("ui:pick-kind"))
        is Route.PickName -> show(menu.names(ui, route.rulesetId), game.text("ui:pick-name"))
        Route.ConfirmPause -> Confirm(game.text("ui:pause-confirm"), ui, navigator, list, modifier, padding) {
            navigator.home()
            model.pause()
        }
        Route.ConfirmNewEgg -> {
            val living = ui.snapshot.pet?.let { it.stage != Stage.DEAD } ?: false
            val question = game.text(if (living) "ui:new-egg-release" else "ui:new-egg-confirm")
            Confirm(question, ui, navigator, list, modifier, padding) {
                navigator.back()
                navigator.open(Route.PickKind)
            }
        }
        Route.Home, Route.Status, is Route.Play, is Route.PickPet -> Unit
    }
}

@Composable
private fun TimeStep(game: GameContent, title: String, minute: Int, modifier: Modifier, onMove: (Int) -> Unit, onAccept: () -> Unit) =
    PixelStepper(
        title = game.text(title),
        value = timeFormat(game)(minute),
        less = game.text("ui:earlier"),
        more = game.text("ui:later"),
        accept = game.text("ui:ok"),
        modifier = modifier,
        onLess = { onMove(-ActivePeriod.STEP) },
        onMore = { onMove(ActivePeriod.STEP) },
        onAccept = onAccept,
    )

@Composable
private fun timeFormat(game: GameContent): (Int) -> String {
    val fullDay = isFullDay()
    return { minute ->
        val time = timeText(minute, fullDay)
        if (fullDay) time else time.removePrefix("0").removeSuffix(":00") + game.text(if (minute < NOON) "ui:am" else "ui:pm")
    }
}

@Composable
private fun hoursFormat(game: GameContent): (ActivePeriod) -> String {
    val time = timeFormat(game)
    return { "${time(it.from)}-${time(it.to)}" }
}

private const val NOON = 12 * 60

@Composable
private fun Confirm(
    text: String,
    ui: PetUi,
    navigator: Navigator,
    list: LazyListState,
    modifier: Modifier,
    padding: PaddingValues,
    onAccept: () -> Unit,
) = PixelDialog(text, ui.game.text("ui:yes"), ui.game.text("ui:no"), modifier, list, padding, navigator::back, onAccept)

enum class StatusPage { HEARTS, NUMBERS }

@Composable
fun StatusContent(page: StatusPage, ui: PetUi, modifier: Modifier = Modifier) {
    val pet = ui.snapshot.pet ?: return
    val game = ui.game
    val dim = LocalRetro.current.colors.dim
    Column(
        modifier,
        verticalArrangement = Arrangement.spacedBy(pixels(3), Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (page) {
            StatusPage.HEARTS -> {
                PixelText(pet.name)
                PixelText(game.text("ui:hunger"), color = dim)
                PixelHearts(heartsOf(pet.hunger), game.text("ui:hunger"))
                PixelText(game.text("ui:happy"), color = dim)
                PixelHearts(heartsOf(pet.happy), game.text("ui:happy"))
            }
            StatusPage.NUMBERS -> {
                PixelText(game.text(pet.species))
                PixelText("${game.text("ui:age")} ${pet.age}")
                PixelText("${game.text("ui:weight")} ${pet.weight}")
                PixelText(game.text("ui:discipline"), color = dim)
                PixelBlocks(heartsOf(pet.discipline), HEARTS, game.text("ui:discipline"))
            }
        }
    }
}

fun farewellRows(ui: PetUi, navigator: Navigator): List<PixelRow> =
    listOf(PixelRow(ui.game.text("ui:new-egg"), "check") { navigator.open(Route.PickKind) })

fun farewellText(ui: PetUi, pet: PetState): String = listOfNotNull(
    "${ui.game.text("ui:died")} ${pet.name}",
    "${ui.game.text("ui:age")} ${pet.age}",
    ui.game.text("ui:laid-egg").takeIf { pet.laidEgg },
).joinToString("\n")

@Composable
fun NoticeScreen(
    notice: SyncNotice,
    ui: PetUi,
    model: PetViewModel,
    list: LazyListState,
    modifier: Modifier = Modifier,
    padding: PaddingValues = NO_PADDING,
    onSeen: () -> Unit,
) {
    val game = ui.game
    when (notice) {
        is SyncNotice.UpdateNeeded -> PixelList(
            rows = listOf(PixelRow(game.text("ui:ok"), "check", onClick = onSeen)),
            modifier = modifier,
            text = game.text(if (notice.here) "ui:sync-update-here" else "ui:sync-update-there"),
            state = list,
            padding = padding,
        )
        is SyncNotice.WhichPet -> PixelList(
            rows = listOf(notice.local to "ui:this-device", notice.remote to "ui:other-device").mapNotNull { (packet, place) ->
                packet.save?.pet?.let { pet ->
                    PixelRow("${pet.name} ${game.text(pet.species)}", value = game.text(place)) { model.keepPet(packet.deviceId) }
                }
            },
            modifier = modifier,
            text = game.text("ui:which-pet"),
            state = list,
            padding = padding,
        )
    }
}

private enum class WelcomeStep { NOTIFICATIONS, ALARMS }

@Composable
fun WelcomeScreen(
    ui: PetUi,
    model: PetViewModel,
    list: LazyListState,
    modifier: Modifier = Modifier,
    padding: PaddingValues = NO_PADDING,
) {
    val context = LocalContext.current
    val steps = remember { missingSteps(context) }
    var done by rememberSaveable { mutableIntStateOf(0) }
    val next: () -> Unit = { done++ }
    val activity = LocalActivity.current
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { next() }
    val open: (Intent) -> Unit = { screen ->
        try {
            settings.launch(screen)
        } catch (_: ActivityNotFoundException) {
            next()
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val canAskAgain = activity?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) != false
        if (granted && context.appGraph.notifier.isAllowed || !granted && canAskAgain) next() else open(notificationSettings(context))
    }
    val step = steps.getOrNull(done)
    if (step == null) {
        LaunchedEffect(Unit) { model.finishWelcome() }
        return
    }
    val allow: () -> Unit = {
        when (step) {
            WelcomeStep.NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                open(notificationSettings(context))
            }
            WelcomeStep.ALARMS -> open(exactAlarmSettings(context))
        }
    }
    val text = when (step) {
        WelcomeStep.NOTIFICATIONS -> "ui:welcome-notifications"
        WelcomeStep.ALARMS -> "ui:welcome-alarms"
    }
    PixelList(
        rows = listOf(
            PixelRow(ui.game.text("ui:allow"), "check", onClick = allow),
            PixelRow(ui.game.text("ui:skip"), "close", onClick = next),
        ),
        modifier = modifier,
        title = ui.game.text("ui:welcome"),
        text = ui.game.text(text),
        state = list,
        padding = padding,
    )
}

private fun missingSteps(context: Context): List<WelcomeStep> = listOfNotNull(
    WelcomeStep.NOTIFICATIONS.takeIf { !context.appGraph.notifier.isAllowed },
    WelcomeStep.ALARMS.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !context.appGraph.alarm.isExact },
)

private fun notificationSettings(context: Context): Intent =
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

private fun exactAlarmSettings(context: Context): Intent =
    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:${context.packageName}".toUri())
