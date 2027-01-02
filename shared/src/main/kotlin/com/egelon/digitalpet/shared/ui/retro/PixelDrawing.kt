package com.egelon.digitalpet.shared.ui.retro

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.egelon.digitalpet.core.pixel.PixelFont
import com.egelon.digitalpet.core.pixel.Sprite
import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val DARKEST = 3

fun DrawScope.drawSprite(sprite: Sprite, left: Float, top: Float, pixel: Int, color: Color) =
    drawSprite(sprite, left, top, pixel) { value ->
        if (value > 0) color.copy(alpha = color.alpha * value.coerceAtMost(DARKEST) / DARKEST) else Color.Transparent
    }

fun DrawScope.drawSprite(sprite: Sprite, left: Float, top: Float, pixel: Int, colorOf: (Int) -> Color) {
    for (y in 0 until sprite.height) {
        var x = 0
        while (x < sprite.width) {
            val value = sprite[x, y]
            val from = x
            while (x < sprite.width && sprite[x, y] == value) x++
            if (value != Sprite.TRANSPARENT) {
                drawRect(
                    color = colorOf(value),
                    topLeft = Offset(left + from * pixel, top + y * pixel),
                    size = Size((x - from) * pixel.toFloat(), pixel.toFloat()),
                )
            }
        }
    }
}

fun DrawScope.drawText(text: String, font: PixelFont, left: Float, top: Float, pixel: Int, color: Color) {
    var x = left
    text.forEach { char ->
        font.glyph(char)?.let { drawSprite(it, x, top, pixel, color) }
        x += font.advance(char) * pixel
    }
}

fun DrawScope.drawPanel(left: Float, top: Float, width: Float, height: Float, pixel: Int, color: Color) {
    drawRect(color, Offset(left + 2 * pixel, top), Size(width - 4 * pixel, height))
    drawRect(color, Offset(left + pixel, top + pixel), Size(width - 2 * pixel, height - 2 * pixel))
    drawRect(color, Offset(left, top + 2 * pixel), Size(width, height - 4 * pixel))
}

fun DrawScope.drawDisc(pixel: Int, color: Color) {
    val across = (size.width / pixel).toInt()
    val edge = (size.width - across * pixel) / 2
    val radius = across / 2f
    repeat(across) { row ->
        val away = row + 0.5f - radius
        val half = sqrt(maxOf(0f, radius * radius - away * away)).roundToInt()
        val left = edge + (radius - half) * pixel
        drawRect(color, Offset(left, edge + row * pixel), Size(half * 2f * pixel, pixel.toFloat()))
    }
}
