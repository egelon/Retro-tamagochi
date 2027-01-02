package com.egelon.digitalpet.shared.ui.retro

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.egelon.digitalpet.core.pixel.HomePicture
import kotlin.math.abs
import kotlin.math.sign

class PetTouch(
    val onTap: () -> Unit,
    val onStroke: () -> Unit,
    val onSwipePoop: () -> Unit,
)

fun Modifier.petGestures(pixel: Int, scale: Int, reach: Rect, picture: () -> HomePicture?, touch: PetTouch): Modifier = composed {
    var origin by remember { mutableStateOf(Offset.Zero) }
    val handler by rememberUpdatedState(touch)
    val allowed by rememberUpdatedState(reach)
    val current by rememberUpdatedState(picture)
    onGloballyPositioned { origin = it.positionInRoot() }
        .systemGestureExclusion { allowed.translate(-it.positionInRoot()).intersect(it.size.toSize().toRect()) }
        .pointerInput(pixel, scale) {
            val step = pixel * scale
            awaitEachGesture {
                val down = awaitFirstDown()
                if (!allowed.contains(origin + down.position)) return@awaitEachGesture
                val x = down.position.x / pixel
                val y = down.position.y / pixel
                val shown = current() ?: return@awaitEachGesture
                when {
                    shown.poops.any { it.contains(x, y) } -> {
                        down.consume()
                        if (follow(down.id, GestureTracker(step)).distance >= SWIPE_PIXELS * step) handler.onSwipePoop()
                    }
                    shown.pet?.contains(x, y) == true -> {
                        down.consume()
                        val tracker = follow(down.id, GestureTracker(step))
                        when {
                            tracker.isRub -> handler.onStroke()
                            tracker.distance < viewConfiguration.touchSlop -> handler.onTap()
                        }
                    }
                }
            }
        }
}

private suspend fun AwaitPointerEventScope.follow(id: PointerId, tracker: GestureTracker): GestureTracker {
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == id } ?: return tracker
        tracker.move(change.positionChange())
        change.consume()
        if (!change.pressed) return tracker
    }
}

internal class GestureTracker(pixel: Int) {
    private val shortestRub = RUB_PIXELS * pixel
    private var direction = 0f
    private var stretch = 0f
    private var turns = 0
    var distance = 0f
        private set

    val isRub: Boolean get() = turns >= TURNS_PER_RUB

    fun move(change: Offset) {
        distance += change.getDistance()
        val step = if (abs(change.x) >= abs(change.y)) change.x else change.y
        if (step == 0f) return
        if (sign(step) == direction) {
            stretch += abs(step)
            return
        }
        if (stretch >= shortestRub) turns++
        direction = sign(step)
        stretch = abs(step)
    }

    private companion object {
        const val RUB_PIXELS = 3
        const val TURNS_PER_RUB = 2
    }
}

private const val SWIPE_PIXELS = 5
