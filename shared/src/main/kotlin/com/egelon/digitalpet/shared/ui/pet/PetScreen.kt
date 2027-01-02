package com.egelon.digitalpet.shared.ui.pet

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.egelon.digitalpet.core.content.Gesture
import com.egelon.digitalpet.core.content.NeedDef
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.heartsOf
import com.egelon.digitalpet.core.pixel.PixelFrame
import com.egelon.digitalpet.shared.ui.PetUi
import com.egelon.digitalpet.shared.ui.PetViewModel
import com.egelon.digitalpet.shared.ui.Playing
import com.egelon.digitalpet.shared.ui.retro.LcdView
import com.egelon.digitalpet.shared.ui.retro.LocalRetro
import com.egelon.digitalpet.shared.ui.retro.PetTouch
import com.egelon.digitalpet.shared.ui.retro.PixelBubble
import com.egelon.digitalpet.shared.ui.retro.PixelHearts
import com.egelon.digitalpet.shared.ui.retro.PixelText
import com.egelon.digitalpet.shared.ui.retro.petGestures
import com.egelon.digitalpet.shared.ui.retro.pixels
import kotlinx.coroutines.delay

@Composable
fun PetScreen(
    model: PetViewModel,
    ui: PetUi,
    pixel: Int,
    reach: Rect,
    modifier: Modifier = Modifier,
    onNeed: (Pair<String, NeedDef>) -> Unit,
) {
    val pet = ui.snapshot.pet ?: return
    val art = ui.game.artOf(pet)
    val kit = LocalRetro.current
    val scenes by model.scenes.collectAsStateWithLifecycle()
    val playing = scenes.firstOrNull()
    val need = ui.snapshot.needs.firstOrNull()
    val hasBubble = need != null && playing == null
    var peeking by remember { mutableStateOf(false) }
    val time = rememberTime(if (kit.still) 0 else HOME_STEP_MS)
    val picture = remember(ui.game, pet, hasBubble, time) { ui.game.homeView.picture(pet, time, hasBubble) }
    val sceneFrame = playing?.let { rememberSceneFrame(it, ui, art.screen.id, kit.still, model::sceneEnded) }
    val touch = PetTouch(
        onTap = {
            peeking = true
            model.greet()
        },
        onStroke = { gestureActivity(ui, Gesture.STROKE)?.let(model::care) },
        onSwipePoop = { gestureActivity(ui, Gesture.SWIPE_POOP)?.let(model::care) },
    )
    if (peeking) {
        LaunchedEffect(Unit) {
            delay(PEEK_MS)
            peeking = false
        }
    }
    LcdView(
        frame = sceneFrame ?: picture.frame,
        screen = art.screen,
        pixel = pixel,
        description = describe(ui, pet),
        modifier = modifier,
    ) {
        Box(
            Modifier.fillMaxSize().petGestures(pixel, art.scale, reach, { picture.takeIf { playing == null } }, touch),
        )
        if (need != null && hasBubble) {
            PixelBubble(need.second.icon, kit.text("need:${need.first}"), art, pixel) { onNeed(need) }
        }
        if (peeking) Peek(pet)
    }
}

@Composable
private fun BoxScope.Peek(pet: PetState) {
    val kit = LocalRetro.current
    Column(
        Modifier.align(Alignment.Center).matchParentSize().background(kit.colors.background.copy(alpha = PEEK_SHADE)),
        verticalArrangement = Arrangement.spacedBy(pixels(2), Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PixelHearts(heartsOf(pet.hunger), kit.text("ui:hunger"))
        PixelHearts(heartsOf(pet.happy), kit.text("ui:happy"))
        PixelText("${kit.text("ui:age")} ${pet.age}")
    }
}

@Composable
private fun rememberSceneFrame(
    playing: Playing,
    ui: PetUi,
    screenId: String,
    still: Boolean,
    onEnd: (Int) -> Unit,
): PixelFrame {
    val scene = playing.play.scene
    var elapsed by remember(playing.number) { mutableLongStateOf(if (still) scene.lengthMs - 1L else 0L) }
    LaunchedEffect(playing.number) {
        if (still) {
            delay(STILL_SCENE_MS)
        } else {
            val start = System.nanoTime()
            while (elapsed < scene.lengthMs) {
                delay(SCENE_STEP_MS)
                elapsed = (System.nanoTime() - start) / NANOS_PER_MILLI
            }
        }
        onEnd(playing.number)
    }
    val shown = minOf(elapsed, scene.lengthMs - 1L).toInt()
    return remember(playing.number, shown, screenId) {
        ui.game.scenes.frame(scene, playing.play.species, playing.play.speciesBefore, shown, screenId)
    }
}

@Composable
internal fun rememberTime(stepMs: Long): Long {
    var time by remember { mutableLongStateOf(0L) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(stepMs, owner) {
        if (stepMs == 0L) return@LaunchedEffect
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                time = System.currentTimeMillis() / stepMs * stepMs
                delay(stepMs)
            }
        }
    }
    return time
}

private fun gestureActivity(ui: PetUi, gesture: Gesture): String? =
    ui.game.content.activities.values.firstOrNull { it.gesture == gesture }?.id

internal fun describe(ui: PetUi, pet: PetState): String = listOfNotNull(
    pet.name,
    ui.game.text(pet.species),
    ui.game.text("ui:asleep").takeIf { pet.asleep },
    ui.snapshot.needs.firstOrNull()?.let { ui.game.text("need:${it.first}") },
).joinToString(", ")

private const val HOME_STEP_MS = 125L
private const val SCENE_STEP_MS = 66L
private const val STILL_SCENE_MS = 1500L
private const val PEEK_MS = 2000L
private const val PEEK_SHADE = 0.88f
private const val NANOS_PER_MILLI = 1_000_000L
