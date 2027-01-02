package com.egelon.digitalpet.shared.ui.retro

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import com.egelon.digitalpet.core.content.LookDef
import com.egelon.digitalpet.core.content.ScreenDef
import com.egelon.digitalpet.core.pixel.PixelFrame
import kotlin.math.roundToInt

class LcdPainter(val screen: ScreenDef, val look: LookDef) {
    private val dark = colorOf(look.tint.dark)
    private val light = colorOf(look.tint.light)
    private val palette = screen.palette.map(::colorOf).map(::tinted)
    val panel: Color = lerp(palette.first(), Color.Black, PANEL_SHADE)
    val lightest: Color get() = palette.first()
    val darkest: Color get() = palette.last()
    private val ghosted = Array(palette.size) { current ->
        IntArray(palette.size) { previous -> lerp(palette[current], palette[previous], look.ghosting).toArgb() }
    }

    fun color(number: Int): Color = palette[number]

    fun gap(pixel: Int): Int =
        if (look.dotGap <= 0f || pixel < SMALLEST_WITH_GAP) 0 else (look.dotGap * pixel).roundToInt().coerceAtLeast(1)

    fun fill(target: Bitmap, frame: PixelFrame, previous: PixelFrame = frame) {
        for (y in 0 until frame.height) {
            for (x in 0 until frame.width) target.setPixel(x, y, ghosted[frame[x, y]][previous[x, y]])
        }
    }

    fun bitmap(frame: PixelFrame, pixel: Int): Bitmap {
        val dots = Bitmap.createBitmap(frame.width, frame.height, Bitmap.Config.ARGB_8888).also { fill(it, frame) }
        val result = Bitmap.createScaledBitmap(dots, frame.width * pixel, frame.height * pixel, false)
            .copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(result)
        lines(frame.width, frame.height, pixel) { left, top, right, bottom, color ->
            canvas.drawRect(left, top, right, bottom, Paint().apply { this.color = color.toArgb() })
        }
        return result
    }

    fun square(frame: PixelFrame, pixel: Int): Bitmap {
        val side = maxOf(frame.width, frame.height) * pixel
        val result = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        Canvas(result).apply {
            drawColor(lightest.toArgb())
            drawBitmap(bitmap(frame, pixel), 0f, (side - frame.height * pixel) / 2f, null)
        }
        return result
    }

    fun lines(columns: Int, rows: Int, pixel: Int, draw: (Float, Float, Float, Float, Color) -> Unit) {
        val gap = gap(pixel)
        val width = columns * pixel.toFloat()
        val height = rows * pixel.toFloat()
        if (look.scanlines > 0f) {
            val shade = Color.Black.copy(alpha = look.scanlines)
            repeat(rows) { draw(0f, (it + HALF) * pixel, width, (it + 1f) * pixel, shade) }
        }
        if (gap == 0) return
        repeat(columns) { draw((it + 1f) * pixel - gap, 0f, (it + 1f) * pixel, height, panel) }
        repeat(rows) { draw(0f, (it + 1f) * pixel - gap, width, (it + 1f) * pixel, panel) }
    }

    private fun tinted(color: Color): Color = lerp(color, lerp(dark, light, brightness(color)), look.tint.strength)

    private fun brightness(color: Color): Float = (RED * color.red + GREEN * color.green + BLUE * color.blue)

    private companion object {
        const val PANEL_SHADE = 0.13f
        const val SMALLEST_WITH_GAP = 5
        const val HALF = 0.5f
        const val RED = 0.299f
        const val GREEN = 0.587f
        const val BLUE = 0.114f
    }
}
