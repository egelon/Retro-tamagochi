package com.egelon.digitalpet.wear

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.wear.compose.foundation.pager.VerticalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import com.egelon.digitalpet.core.catalog.GameInput
import com.egelon.digitalpet.core.content.GameInputKind
import com.egelon.digitalpet.core.model.Now
import com.egelon.digitalpet.shared.ui.Navigator
import com.egelon.digitalpet.shared.ui.PetUi
import com.egelon.digitalpet.shared.ui.PetViewModel
import com.egelon.digitalpet.shared.ui.Route
import com.egelon.digitalpet.shared.ui.StatusContent
import com.egelon.digitalpet.shared.ui.StatusPage
import com.egelon.digitalpet.shared.ui.game.GameScreen
import com.egelon.digitalpet.shared.ui.retro.LocalRetro
import com.egelon.digitalpet.shared.ui.retro.PixelClock
import com.egelon.digitalpet.shared.ui.retro.pixels
import kotlin.math.abs
import kotlin.math.sign

@Composable
fun StatusPager(ui: PetUi) {
    val pages = StatusPage.entries
    val state = rememberPagerState { pages.size }
    val colors = LocalRetro.current.colors
    Box(Modifier.fillMaxSize()) {
        VerticalPager(state) { page -> StatusContent(pages[page], ui, Modifier.fillMaxSize()) }
        Column(
            Modifier.align(Alignment.CenterEnd).padding(end = pixels(2)),
            verticalArrangement = Arrangement.spacedBy(pixels(3)),
        ) {
            pages.indices.forEach { index ->
                Spacer(Modifier.size(pixels(1)).background(if (index == state.currentPage) colors.text else colors.dim))
            }
        }
    }
}

@Composable
fun GamePage(route: Route.Play, ui: PetUi, model: PetViewModel, navigator: Navigator) {
    DisposableEffect(Unit) { onDispose { if (navigator.current != route) model.leaveGame() } }
    val turns = GameInputKind.ROTATE in ui.game.content.games.getValue(route.gameId).inputs
    var turned by remember { mutableFloatStateOf(0f) }
    val modifier = if (turns) {
        Modifier.onRotaryScrollEvent {
            turned += it.verticalScrollPixels
            if (abs(turned) >= TURN_PX) {
                model.input(GameInput.Rotate(sign(turned).toInt()))
                turned = 0f
            }
            true
        }.requestFocusOnHierarchyActive().focusable()
    } else {
        Modifier
    }
    GameScreen(model, ui, modifier, navigator::home)
}

@Composable
fun AmbientScreen(ui: PetUi, now: Now) {
    val pet = ui.snapshot.pet ?: return
    val kit = LocalRetro.current
    val outline = ui.game.homeView.outline(pet, ui.game.screenOf(pet).colors - 1)
    val shift = (now.epochMs / MILLIS_PER_MINUTE % SHIFTS).toInt()
    Column(
        Modifier.fillMaxSize().offset(x = pixels(shift), y = pixels(shift)),
        verticalArrangement = Arrangement.spacedBy(pixels(6), Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PixelClock(now, color = kit.colors.ambient)
        Spacer(
            Modifier.size(pixels(outline.width), pixels(outline.height)).drawBehind {
                val pixel = kit.pixel.toFloat()
                for (y in 0 until outline.height) {
                    for (x in 0 until outline.width) {
                        if (outline[x, y] == 1) {
                            drawRect(
                                kit.colors.ambient,
                                Offset(x * pixel, y * pixel),
                                Size(pixel, pixel),
                            )
                        }
                    }
                }
            },
        )
    }
}

private const val MILLIS_PER_MINUTE = 60_000L
private const val SHIFTS = 3
private const val TURN_PX = 48f
