package com.egelon.digitalpet.mobile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import com.egelon.digitalpet.shared.ui.MenuScreen
import com.egelon.digitalpet.shared.ui.Navigator
import com.egelon.digitalpet.shared.ui.NoticeScreen
import com.egelon.digitalpet.shared.ui.PetMenu
import com.egelon.digitalpet.shared.ui.PetPhase
import com.egelon.digitalpet.shared.ui.PetUi
import com.egelon.digitalpet.shared.ui.PetViewModel
import com.egelon.digitalpet.shared.ui.Route
import com.egelon.digitalpet.shared.ui.StatusContent
import com.egelon.digitalpet.shared.ui.StatusPage
import com.egelon.digitalpet.shared.ui.WelcomeScreen
import com.egelon.digitalpet.shared.ui.farewellRows
import com.egelon.digitalpet.shared.ui.farewellText
import com.egelon.digitalpet.shared.ui.pet.PetScreen
import com.egelon.digitalpet.shared.ui.retro.LocalRetro
import com.egelon.digitalpet.shared.ui.retro.PixelButton
import com.egelon.digitalpet.shared.ui.retro.PixelClock
import com.egelon.digitalpet.shared.ui.retro.PixelList
import com.egelon.digitalpet.shared.ui.retro.PixelRow
import com.egelon.digitalpet.shared.ui.retro.PixelText
import com.egelon.digitalpet.shared.ui.retro.lcdPixelFor
import com.egelon.digitalpet.shared.ui.retro.pixels

@Composable
fun PetPane(ui: PetUi, model: PetViewModel, navigator: Navigator, isPetHere: Boolean) {
    val menu = remember(model, navigator) { PetMenu(model, navigator) }
    val kit = LocalRetro.current
    val pet = ui.snapshot.pet
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val lines = with(LocalDensity.current) { (kit.pixel * LINES_AROUND_LCD).toDp() }
        val room = maxHeight - lines
        val pixel = with(LocalDensity.current) {
            lcdPixelFor(minOf(maxWidth - pixels(4), WIDEST_LCD).roundToPx(), room.roundToPx(), ui.game.screenOf(pet))
        }
        Column(verticalArrangement = Arrangement.spacedBy(pixels(3)), horizontalAlignment = Alignment.CenterHorizontally) {
            if (pet?.isPaused == true) PixelText(kit.text("ui:paused"), color = kit.colors.accent) else PixelClock(model.now())
            if (pet != null && isPetHere) {
                PetScreen(model, ui, pixel, phoneReach()) { menu.answer(ui, it) }
                PixelText(pet.name)
            }
        }
    }
}

@Composable
private fun phoneReach(): Rect {
    val window = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val edges = WindowInsets.systemGestures
    return Rect(
        edges.getLeft(density, direction).toFloat(),
        edges.getTop(density).toFloat(),
        window.width - edges.getRight(density, direction).toFloat(),
        window.height - edges.getBottom(density).toFloat(),
    )
}

@Composable
fun HomeControls(ui: PetUi, model: PetViewModel, navigator: Navigator, alignment: Alignment) {
    val list = rememberLazyListState()
    var seen by rememberSaveable { mutableStateOf(false) }
    val notice = ui.notice
    val pet = ui.snapshot.pet
    when {
        ui.phase == PetPhase.WELCOME -> WelcomeScreen(ui, model, list)
        notice != null && !seen -> NoticeScreen(notice, ui, model, list) { seen = true }
        pet == null -> MenuScreen(Route.PickName, ui, model, navigator, list)
        ui.phase == PetPhase.DEAD -> PixelList(farewellRows(ui, navigator), text = farewellText(ui, pet), state = list)
        ui.phase == PetPhase.PAUSED -> PixelList(listOf(PixelRow(ui.game.text("ui:resume"), "check", onClick = model::resume)), state = list)
        else -> CareGrid(ui, model, navigator, alignment)
    }
}

@Composable
private fun CareGrid(ui: PetUi, model: PetViewModel, navigator: Navigator, alignment: Alignment) {
    val menu = remember(model, navigator) { PetMenu(model, navigator) }
    val kit = LocalRetro.current
    val items = menu.items(ui)
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = alignment) {
        val cell = pixels(items.maxOf { kit.font.width(it.label) } + COLUMNS_AROUND_LABEL)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minOf(cell, maxWidth)),
            modifier = Modifier.widthIn(max = WIDEST_GRID),
            contentPadding = PaddingValues(pixels(1)),
            horizontalArrangement = Arrangement.spacedBy(pixels(1)),
            verticalArrangement = Arrangement.spacedBy(pixels(1)),
        ) {
            items(items, key = { it.key }) { item ->
                PixelButton(item.label, Modifier.fillMaxWidth(), item.icon, onClick = item.onUse)
            }
        }
    }
}

@Composable
fun MenuPane(route: Route, ui: PetUi, model: PetViewModel, navigator: Navigator) =
    MenuScreen(route, ui, model, navigator, rememberLazyListState())

@Composable
fun StatusPane(ui: PetUi) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(pixels(4)),
        verticalArrangement = Arrangement.spacedBy(pixels(6), Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        StatusPage.entries.forEach { StatusContent(it, ui) }
    }
}

private val WIDEST_LCD = 640.dp
private val WIDEST_GRID = 640.dp
private const val LINES_AROUND_LCD = 20
private const val COLUMNS_AROUND_LABEL = 20
