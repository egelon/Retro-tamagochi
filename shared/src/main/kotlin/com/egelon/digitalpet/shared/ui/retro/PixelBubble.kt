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

private const val COLUMNS = 11
private const val ROWS = 11
private const val TAIL_ROW = 8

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
    val sprite = kit.icon(icon)
    val density = LocalDensity.current
    val width = with(density) { ((COLUMNS + 1) * pixel).toDp() }
    val height = with(density) { (ROWS * pixel).toDp() }
    val left = (art.columns - COLUMNS - 1) * pixel
    Spacer(
        modifier
            .offset { IntOffset(left, 0) }
            .size(width, height)
            .drawBehind {
                bubble(pixel, painter.darkest, painter.lightest)
                val x = 1 + (COLUMNS - sprite.width) / 2
                val y = (ROWS - sprite.height) / 2
                drawSprite(sprite, x * pixel.toFloat(), y * pixel.toFloat(), pixel, painter.darkest)
            }
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
    )
}

private fun DrawScope.bubble(pixel: Int, line: Color, paper: Color) {
    fun block(x: Int, y: Int, width: Int, height: Int, color: Color) = drawRect(
        color,
        Offset(x * pixel.toFloat(), y * pixel.toFloat()),
        Size(width * pixel.toFloat(), height * pixel.toFloat()),
    )
    block(2, 0, COLUMNS - 2, ROWS, line)
    block(1, 1, COLUMNS, ROWS - 2, line)
    block(2, 1, COLUMNS - 2, ROWS - 2, paper)
    block(0, TAIL_ROW, 1, 1, line)
}
