package com.egelon.digitalpet.shared.ui.retro

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import com.egelon.digitalpet.core.pixel.ScreenArt
import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val COLUMNS = 11
private const val ROWS = 11
private const val TAIL_ROW = 8
private const val CORNER = 2
private const val HALF = 0.5f

@Composable
fun PixelBubble(
    icon: String,
    description: String,
    art: ScreenArt,
    dot: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val kit = LocalRetro.current
    val pixel = dot * art.scale
    val look = kit.look(art.screen)
    val painter = remember(art, look) { LcdPainter(art.screen, look) }
    val sprite = art.icon(icon)
    val density = LocalDensity.current
    val width = with(density) { ((COLUMNS + 1) * pixel).toDp() }
    val height = with(density) { (ROWS * pixel).toDp() }
    val left = (art.columns - COLUMNS - 1) * pixel
    Spacer(
        modifier
            .offset { IntOffset(left, 0) }
            .size(width, height)
            .drawBehind {
                bubble(dot, art.scale, painter.darkest, painter.lightest)
                val x = art.scale + (COLUMNS * art.scale - sprite.width) / 2
                val y = (ROWS * art.scale - sprite.height) / 2
                drawSprite(sprite, x * dot.toFloat(), y * dot.toFloat(), dot, painter::color)
            }
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
    )
}

private fun DrawScope.bubble(dot: Int, scale: Int, line: Color, paper: Color) {
    fun row(x: Int, y: Int, width: Int, color: Color) =
        drawRect(color, Offset(x * dot.toFloat(), y * dot.toFloat()), Size(width * dot.toFloat(), dot.toFloat()))
    fun rounded(edge: Int, color: Color) {
        val width = COLUMNS * scale - 2 * edge
        val height = ROWS * scale - 2 * edge
        repeat(height) { y ->
            val inset = inset(minOf(y, height - 1 - y), CORNER * scale - edge)
            row(scale + edge + inset, edge + y, width - 2 * inset, color)
        }
    }
    rounded(0, line)
    rounded(1, paper)
    repeat(scale) { row(scale - 1 - it, TAIL_ROW * scale + it, it + 1, line) }
}

private fun inset(row: Int, radius: Int): Int {
    val rise = radius - row - HALF
    return if (rise <= 0) 0 else (radius - sqrt(radius * radius - rise * rise)).roundToInt()
}
