package com.egelon.digitalpet.shared.ui.retro

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

data class StripItem(val key: String, val icon: String, val label: String, val onUse: () -> Unit)

@Stable
class StripState(private val still: Boolean, start: Int = 0) {
    private val turned = Animatable(start.toFloat())
    val position: Float get() = turned.value
    val middle: Int get() = turned.targetValue.roundToInt()

    fun selected(count: Int): Int = middle.mod(count)

    suspend fun turnBy(steps: Int) = settle(middle + steps)

    suspend fun turnTo(index: Int, count: Int) {
        val ahead = (index - selected(count)).mod(count)
        settle(middle + if (ahead * 2 > count) ahead - count else ahead)
    }

    suspend fun drag(steps: Float) = turned.snapTo(position + steps)

    suspend fun settle(target: Int = position.roundToInt()) {
        if (still) turned.snapTo(target.toFloat()) else turned.animateTo(target.toFloat(), tween(TURN_MS))
    }

    private companion object {
        const val TURN_MS = 160
    }
}

@Composable
fun PixelStrip(items: List<StripItem>, state: StripState, shape: StripShape, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val drag = rememberDraggableState { delta -> scope.launch { state.drag(-delta / shape.step) } }
    Box(modifier.fillMaxSize()) {
        val density = LocalDensity.current
        Spacer(
            Modifier
                .offset { IntOffset(shape.left.roundToInt(), 0) }
                .fillMaxSize()
                .draggable(drag, Orientation.Vertical, onDragStopped = { scope.launch { state.settle() } }),
        )
        val center = state.position
        val first = floor(center).toInt() - VISIBLE_EACH_SIDE
        val size = with(density) { (shape.radius * 2).toDp() }
        val shown = (first..first + 2 * VISIBLE_EACH_SIDE + 1).filter { shape.spot(it - center) != null }
            .sortedBy { abs(it - center) }.take(items.size)
        for (index in shown) {
            key(index) {
                val item = items[index.mod(items.size)]
                StripButton(
                    item = item,
                    distance = abs(index - center),
                    isMiddle = index == state.middle,
                    modifier = Modifier
                        .offset {
                            val spot = shape.spot(index - state.position) ?: Spot(-shape.radius * 2, 0f)
                            IntOffset((spot.x - shape.radius).roundToInt(), (spot.y - shape.radius).roundToInt())
                        }
                        .size(size)
                        .draggable(drag, Orientation.Vertical, onDragStopped = { scope.launch { state.settle() } }),
                    onClick = { if (index == state.middle) item.onUse() else scope.launch { state.settle(index) } },
                )
            }
        }
    }
}

@Composable
private fun StripButton(item: StripItem, distance: Float, isMiddle: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val kit = LocalRetro.current
    val icon = kit.icon(item.icon)
    val presses = remember { MutableInteractionSource() }
    Spacer(
        modifier
            .clip(CircleShape)
            .clickable(presses, indication = null, role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = item.label
                selected = isMiddle
            }
            .drawBehind {
                if (isMiddle) drawDisc(kit.pixel, kit.colors.panel)
                val left = ((size.width - icon.width * kit.pixel) / 2).roundToInt().toFloat()
                val top = ((size.height - icon.height * kit.pixel) / 2).roundToInt().toFloat()
                val alpha = (1f - FADE * distance).coerceIn(FAINTEST, 1f)
                drawSprite(icon, left, top, kit.pixel, kit.colors.text.copy(alpha = alpha))
            },
    )
}

private const val VISIBLE_EACH_SIDE = 4
private const val FADE = 0.3f
private const val FAINTEST = 0.35f
