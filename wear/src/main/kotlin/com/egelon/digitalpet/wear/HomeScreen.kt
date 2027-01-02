package com.egelon.digitalpet.wear

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import com.egelon.digitalpet.core.content.NeedDef
import com.egelon.digitalpet.core.pixel.HomeView
import com.egelon.digitalpet.shared.HomeLayoutKind
import com.egelon.digitalpet.shared.ui.Navigator
import com.egelon.digitalpet.shared.ui.PetMenu
import com.egelon.digitalpet.shared.ui.PetUi
import com.egelon.digitalpet.shared.ui.PetViewModel
import com.egelon.digitalpet.shared.ui.Route
import com.egelon.digitalpet.shared.ui.farewellRows
import com.egelon.digitalpet.shared.ui.farewellText
import com.egelon.digitalpet.shared.ui.pet.PetScreen
import com.egelon.digitalpet.shared.ui.retro.HomeLayout
import com.egelon.digitalpet.shared.ui.retro.LCD_BORDER
import com.egelon.digitalpet.shared.ui.retro.LocalRetro
import com.egelon.digitalpet.shared.ui.retro.PixelButton
import com.egelon.digitalpet.shared.ui.retro.PixelClock
import com.egelon.digitalpet.shared.ui.retro.PixelList
import com.egelon.digitalpet.shared.ui.retro.PixelStrip
import com.egelon.digitalpet.shared.ui.retro.PixelText
import com.egelon.digitalpet.shared.ui.retro.StripState
import com.egelon.digitalpet.shared.ui.retro.WatchFace
import com.egelon.digitalpet.shared.ui.retro.lcdPixelFor
import com.egelon.digitalpet.shared.ui.retro.pixels
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(ui: PetUi, model: PetViewModel, navigator: Navigator) {
    val kit = LocalRetro.current
    val menu = remember(model, navigator) { PetMenu(model, navigator) }
    val items = menu.items(ui)
    val strip = remember { StripState(kit.still) }
    val scope = rememberCoroutineScope()
    val need = ui.snapshot.needs.firstOrNull()
    LaunchedEffect(need?.first) {
        val group = need?.let { menu.groupOf(ui, it.second) }
        val index = items.indexOfFirst { it.key == group }
        if (index >= 0) strip.turnTo(index, items.size)
    }
    val kind = ui.preferences.homeLayout
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .turnsBySteps(enabled = kind == HomeLayoutKind.STRIP) { scope.launch { strip.turnBy(it) } },
    ) {
        val layout = homeLayout(ui, kind, CARE_ICON_COLUMNS + kit.font.width(kit.text("ui:care")))
        PixelClock(model.now(), Modifier.centeredAt(constraints.maxWidth / 2f, layout.clock.top))
        HomeGlass(ui, model, layout) { menu.answer(ui, it) }
        layout.strip?.let { shape ->
            PixelStrip(items, strip, shape)
            val under = layout.lcd.bottom + (LCD_BORDER + LABEL_GAP) * layout.lcdPixel
            PixelText(
                items[strip.selected(items.size)].label,
                Modifier.centeredAt(layout.lcd.left + layout.lcd.width / 2, under).clearAndSetSemantics {},
            )
        }
        layout.care?.let { care ->
            PixelButton(
                label = kit.text("ui:care"),
                icon = "care",
                modifier = Modifier.placedAt(care.left, care.top).size(care.width.toDp(), care.height.toDp()),
            ) { navigator.open(Route.Care) }
        }
    }
}

@Composable
fun PausedScreen(ui: PetUi, model: PetViewModel) {
    val kit = LocalRetro.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val layout = homeLayout(ui, HomeLayoutKind.PET_FIRST, CARE_ICON_COLUMNS + kit.font.width(kit.text("ui:resume")))
        PixelText(kit.text("ui:paused"), Modifier.centeredAt(constraints.maxWidth / 2f, layout.clock.top), kit.colors.accent)
        HomeGlass(ui, model, layout) {}
        layout.care?.let { place ->
            PixelButton(
                label = kit.text("ui:resume"),
                modifier = Modifier.placedAt(place.left, place.top).size(place.width.toDp(), place.height.toDp()),
                onClick = model::resume,
            )
        }
    }
}

@Composable
fun FarewellScreen(ui: PetUi, model: PetViewModel, navigator: Navigator, list: LazyListState, modifier: Modifier) {
    val pet = ui.snapshot.pet ?: return
    PixelList(
        rows = farewellRows(ui, navigator),
        modifier = modifier,
        text = farewellText(ui, pet),
        state = list,
    ) {
        BoxWithConstraints {
            val pixel = lcdPixelFor((constraints.maxWidth * FAREWELL_SHARE).toInt(), Int.MAX_VALUE, ui.game.screenOf(pet))
            PetScreen(model, ui, pixel, Rect.Zero) {}
        }
    }
}

@Composable
private fun BoxWithConstraintsScope.homeLayout(ui: PetUi, kind: HomeLayoutKind, careColumns: Int): HomeLayout {
    val kit = LocalRetro.current
    val density = LocalDensity.current.density
    val art = ui.game.artOf(ui.snapshot.pet)
    return remember(art, kind, careColumns, kit.pixel, constraints, density) {
        HomeLayout.of(
            kind = kind,
            face = WatchFace(constraints.maxWidth, constraints.maxHeight, density, kit.isRound),
            columns = art.screen.width,
            rows = art.screen.height,
            margin = HomeView.MIN_LEFT * art.scale,
            clockWidth = kit.font.width("00:00") * kit.pixel,
            clockHeight = kit.font.height * kit.pixel,
            careWidth = careColumns * kit.pixel,
        )
    }
}

@Composable
private fun BoxWithConstraintsScope.HomeGlass(
    ui: PetUi,
    model: PetViewModel,
    layout: HomeLayout,
    onNeed: (Pair<String, NeedDef>) -> Unit,
) {
    val border = LCD_BORDER * layout.lcdPixel
    PetScreen(
        model = model,
        ui = ui,
        pixel = layout.lcdPixel,
        reach = Rect(
            constraints.maxWidth * WatchFace.LEFT_ZONE,
            constraints.maxHeight * WatchFace.TOP_ZONE,
            constraints.maxWidth.toFloat(),
            constraints.maxHeight.toFloat(),
        ),
        modifier = Modifier.placedAt(layout.lcd.left - border, layout.lcd.top - border),
        onNeed = onNeed,
    )
}

@Composable
private fun Float.toDp() = with(LocalDensity.current) { this@toDp.toDp() }

private fun Modifier.placedAt(left: Float, top: Float): Modifier = offset { IntOffset(left.roundToInt(), top.roundToInt()) }

private fun Modifier.centeredAt(middle: Float, top: Float): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) { placeable.place((middle - placeable.width / 2f).roundToInt(), top.roundToInt()) }
}

@Composable
internal fun Modifier.turnsBySteps(enabled: Boolean, onTurn: (Int) -> Unit): Modifier {
    var turned by remember { mutableFloatStateOf(0f) }
    if (!enabled) return this
    return onRotaryScrollEvent { event ->
        turned += event.verticalScrollPixels
        val steps = (turned / ROTARY_STEP_PX).toInt()
        turned -= steps * ROTARY_STEP_PX
        if (steps != 0) onTurn(steps)
        true
    }.requestFocusOnHierarchyActive().focusable()
}

private const val CARE_ICON_COLUMNS = 20
private const val LABEL_GAP = 2
private const val FAREWELL_SHARE = 0.5f
private const val ROTARY_STEP_PX = 48f
