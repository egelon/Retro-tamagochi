package com.egelon.digitalpet.shared.ui.pet

import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.egelon.digitalpet.core.content.RulesetDef
import com.egelon.digitalpet.core.pixel.PreviewShot
import com.egelon.digitalpet.shared.GameContent
import com.egelon.digitalpet.shared.ui.Navigator
import com.egelon.digitalpet.shared.ui.PetUi
import com.egelon.digitalpet.shared.ui.Route
import com.egelon.digitalpet.shared.ui.retro.LcdView
import com.egelon.digitalpet.shared.ui.retro.LocalRetro
import com.egelon.digitalpet.shared.ui.retro.MIN_TARGET
import com.egelon.digitalpet.shared.ui.retro.PixelButton
import com.egelon.digitalpet.shared.ui.retro.PixelText
import com.egelon.digitalpet.shared.ui.retro.pixels
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.delay

private const val PREVIEW_MS = 3_000L
private const val SETTLE_MS = 100L
private const val BUTTONS = 3
private const val GAP = 2
private val SWIPE = 32.dp

@Composable
fun PetPicker(
    route: Route.PickPet,
    ui: PetUi,
    navigator: Navigator,
    modifier: Modifier = Modifier,
    turns: @Composable Modifier.(onTurn: (Int) -> Unit) -> Modifier = { this },
) {
    val pets = ui.game.content.rulesets.values.filter { it.screen == route.screenId }
    if (pets.isEmpty()) return
    var turned by rememberSaveable { mutableIntStateOf(0) }
    val pet = pets[Math.floorMod(turned, pets.size)]
    val name = ui.game.text(pet.id)
    val onTurn: (Int) -> Unit = { turned += it }
    val kit = LocalRetro.current
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxSize().turns(onTurn).swipes(onTurn), contentAlignment = Alignment.Center) {
        val gap = GAP * kit.pixel
        val button = with(density) { MIN_TARGET.roundToPx() }
        val layout = PickerLayout.of(
            width = constraints.maxWidth,
            height = constraints.maxHeight,
            isRound = kit.isRound,
            screen = ui.game.content.screens.getValue(route.screenId),
            title = kit.font.height * kit.pixel,
            button = button,
            buttons = BUTTONS * button + (BUTTONS - 1) * gap,
            gap = gap,
        )
        Column(
            Modifier.offset { IntOffset(0, layout.shift) },
            verticalArrangement = Arrangement.spacedBy(pixels(GAP)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PixelText(name, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, kit.colors.accent)
            key(pet.id) { Preview(ui.game, pet, layout.pixel) }
            Row(horizontalArrangement = Arrangement.spacedBy(pixels(GAP))) {
                PixelButton(ui.game.text("ui:previous"), icon = "up", showsLabel = false) { onTurn(-1) }
                PixelButton(ui.game.text("ui:ok"), icon = "check", showsLabel = false) { navigator.open(Route.PickName(pet.id)) }
                PixelButton(ui.game.text("ui:next"), icon = "down", showsLabel = false) { onTurn(1) }
            }
        }
    }
}

@Composable
private fun Preview(game: GameContent, pet: RulesetDef, pixel: Int) {
    val shots = PreviewShot.entries
    var shown by remember { mutableIntStateOf(0) }
    val shot = shots[shown]
    var frame by remember(shot) { mutableStateOf(game.homeView.preview(pet, shot), referentialEqualityPolicy()) }
    LaunchedEffect(shot) {
        delay(SETTLE_MS)
        frame = game.homeView.preview(pet, shot)
        delay(PREVIEW_MS - SETTLE_MS)
        shown = (shown + 1) % shots.size
    }
    LcdView(frame, game.content.screens.getValue(pet.screen), pixel, game.text(game.content.fallback(pet, shot.stage).id))
}

@Composable
private fun Modifier.swipes(onTurn: (Int) -> Unit): Modifier {
    val turn by rememberUpdatedState(onTurn)
    return pointerInput(Unit) {
        var moved = 0f
        detectVerticalDragGestures(
            onDragStart = { moved = 0f },
            onDragEnd = { if (abs(moved) >= SWIPE.toPx()) turn(-sign(moved).toInt()) },
        ) { change, amount ->
            change.consume()
            moved += amount
        }
    }
}
