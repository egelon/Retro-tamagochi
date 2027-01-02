package com.egelon.digitalpet.shared.ui.retro

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.egelon.digitalpet.core.pixel.PixelFont

@Composable
fun PixelText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = LocalRetro.current.colors.text,
    scale: Int = 1,
    centered: Boolean = true,
) {
    val kit = LocalRetro.current
    val pixel = kit.pixel * scale
    Layout(
        modifier = modifier
            .semantics { contentDescription = text }
            .drawBehind {
                kit.font.wrap(text, columns(size.width.toInt(), pixel)).forEachIndexed { index, line ->
                    val left = if (centered) ((size.width / pixel).toInt() - kit.font.width(line)) / 2 * pixel else 0
                    drawText(line, kit.font, left.toFloat(), index * kit.font.lineHeight * pixel.toFloat(), pixel, color)
                }
            },
    ) { _, constraints ->
        val lines = kit.font.wrap(text, columns(constraints.maxWidth, pixel))
        val width = lines.maxOf(kit.font::width) * pixel
        val height = heightOf(lines.size, kit.font) * pixel
        layout(constraints.constrainWidth(width), constraints.constrainHeight(height)) {}
    }
}

internal fun heightOf(lines: Int, font: PixelFont): Int = lines * font.lineHeight - font.def.lineGap

private fun columns(width: Int, pixel: Int): Int = if (width == Int.MAX_VALUE) Int.MAX_VALUE else width / pixel

@Composable
fun PixelIcon(
    name: String,
    description: String?,
    modifier: Modifier = Modifier,
    color: Color = LocalRetro.current.colors.text,
    scale: Int = 1,
) {
    val kit = LocalRetro.current
    val sprite = kit.icon(name)
    val labelled = if (description == null) modifier else modifier.semantics { contentDescription = description }
    Spacer(
        labelled
            .size(pixels(sprite.width * scale), pixels(sprite.height * scale))
            .drawBehind { drawSprite(sprite, 0f, 0f, kit.pixel * scale, color) },
    )
}
