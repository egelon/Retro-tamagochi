package com.egelon.digitalpet.shared.ui.retro

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.sqrt

data class PixelRow(
    val label: String,
    val icon: String? = null,
    val value: String? = null,
    val onClick: () -> Unit,
)

private val WIDEST_LIST = 420.dp
private val ROW_HEIGHT = 56.dp
private const val ROUND_HEADER_SHARE = 0.14f
private const val ROUND_END_SHARE = 0.36f

@Composable
fun PixelList(
    rows: List<PixelRow>,
    modifier: Modifier = Modifier,
    title: String? = null,
    text: String? = null,
    state: LazyListState = rememberLazyListState(),
    padding: PaddingValues = PaddingValues(0.dp),
    widest: Dp = WIDEST_LIST,
    header: (@Composable () -> Unit)? = null,
) {
    val kit = LocalRetro.current
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val roundEdge = if (kit.isRound) maxHeight * ROUND_HEADER_SHARE else 0.dp
        val textEdge = if (kit.isRound) maxWidth * ROUND_HEADER_SHARE else pixels(2)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = state,
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding() + maxOf(roundEdge, pixels(4)),
                bottom = padding.calculateBottomPadding() + maxOf(if (kit.isRound) maxHeight * ROUND_END_SHARE else 0.dp, pixels(4)),
            ),
            verticalArrangement = Arrangement.spacedBy(pixels(1), Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
            flingBehavior = ScrollableDefaults.flingBehavior(),
        ) {
            if (header != null) item { header() }
            if (title != null) {
                item { PixelText(title, Modifier.padding(horizontal = textEdge, vertical = pixels(2)).semantics { heading() }) }
            }
            if (text != null) {
                item {
                    PixelText(
                        text,
                        Modifier.widthIn(max = widest).padding(horizontal = textEdge, vertical = pixels(2)),
                        kit.colors.accent,
                    )
                }
            }
            itemsIndexed(rows) { _, row -> ListRow(row, Modifier.widthIn(max = widest)) }
        }
    }
}

@Composable
fun PixelDialog(
    text: String,
    accept: String,
    dismiss: String,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    padding: PaddingValues = PaddingValues(0.dp),
    onDismiss: () -> Unit,
    onAccept: () -> Unit,
) = PixelList(
    rows = listOf(PixelRow(accept, "check", onClick = onAccept), PixelRow(dismiss, "close", onClick = onDismiss)),
    modifier = modifier,
    text = text,
    state = state,
    padding = padding,
)

@Composable
private fun ListRow(row: PixelRow, modifier: Modifier) {
    val kit = LocalRetro.current
    val view = LocalView.current
    val presses = remember { MutableInteractionSource() }
    val pressed by presses.collectIsPressedAsState()
    var top by remember { mutableFloatStateOf(0f) }
    val icon = row.icon?.let(kit::icon)
    val label = if (row.value == null) row.label else "${row.label}\n${row.value}"
    Layout(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = pixels(if (kit.isRound) 0 else 2))
            .onGloballyPositioned { top = it.positionInRoot().y }
            .clickable(presses, indication = null, role = Role.Button, onClick = row.onClick)
            .semantics {
                contentDescription = row.label
                if (row.value != null) stateDescription = row.value
            }
            .drawBehind {
                val pixel = kit.pixel
                val shown = if (kit.isRound) minOf(size.width, chord(top, size.height, view.height, EDGE_PX)) else size.width
                if (shown < size.height) return@drawBehind
                val iconWidth = icon?.let { (it.width + ICON_GAP) * pixel } ?: 0
                val lines = kit.font.wrap(label, room(size.width, iconWidth, pixel, kit.isRound))
                val textWidth = lines.maxOf(kit.font::width) * pixel
                val textHeight = heightOf(lines.size, kit.font) * pixel
                val needed = iconWidth + textWidth + 2 * ICON_GAP * pixel
                val fits = icon == null || needed <= shown
                val width = if (fits) maxOf(shown, minOf(needed.toFloat(), size.width)) else shown
                val left = (size.width - width) / 2
                drawPanel(left, 0f, width, size.height, pixel, if (pressed) kit.colors.dim else kit.colors.panel)
                val contentWidth = if (fits) iconWidth + textWidth else iconWidth - ICON_GAP * pixel
                val start = snap(left + (width - contentWidth) / 2, pixel)
                if (icon != null) drawSprite(icon, start, snap((size.height - icon.height * pixel) / 2, 1), pixel, kit.colors.text)
                if (!fits) return@drawBehind
                val textTop = snap((size.height - textHeight) / 2, 1)
                lines.forEachIndexed { index, line ->
                    val color = if (row.value != null && index == lines.lastIndex) kit.colors.accent else kit.colors.text
                    drawText(line, kit.font, start + iconWidth, textTop + index * kit.font.lineHeight * pixel, pixel, color)
                }
            },
    ) { _, constraints ->
        val pixel = kit.pixel
        val iconWidth = icon?.let { (it.width + ICON_GAP) * pixel } ?: 0
        val lines = kit.font.wrap(label, room(constraints.maxWidth.toFloat(), iconWidth, pixel, kit.isRound)).size
        val height = maxOf(ROW_HEIGHT.roundToPx(), (heightOf(lines, kit.font) + 2 * ICON_GAP) * pixel)
        layout(constraints.maxWidth, height) {}
    }
}

private const val ICON_GAP = 3
private const val EDGE_PX = 6f
private const val ROUND_ROOM = 0.9f

private fun room(width: Float, iconWidth: Int, pixel: Int, isRound: Boolean): Int =
    maxOf((width * (if (isRound) ROUND_ROOM else 1f) - iconWidth).toInt() / pixel - 2 * ICON_GAP, 1)

private fun chord(top: Float, height: Float, diameter: Int, edge: Float): Float {
    val radius = diameter / 2f
    val farthest = abs(top + height / 2 - radius) + height / 2
    val reach = radius - edge
    return if (farthest >= reach) 0f else 2 * sqrt(reach * reach - farthest * farthest)
}

private fun snap(value: Float, pixel: Int): Float = (value / pixel).toInt() * pixel.toFloat()
