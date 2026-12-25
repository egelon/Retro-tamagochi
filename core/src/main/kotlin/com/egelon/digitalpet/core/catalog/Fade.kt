package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.pixel.PixelFrame

object Fade : ScreenEffect {
    override val id = "core:fade"
    override val colorCounts = setOf(4)
    private const val STEPS = 8
    private const val DARKEST = 3
    private val DITHER_ROWS = intArrayOf(3, 1, 2, 0)
    private val SOLID_ROWS = intArrayOf(2, 0, 3, 1)

    override fun apply(f: PixelFrame, progress: Float): PixelFrame {
        val step = (progress * (STEPS + 1)).toInt().coerceIn(0, STEPS)
        val dithered = DITHER_ROWS.take(step)
        val solid = SOLID_ROWS.take((step - DITHER_ROWS.size).coerceAtLeast(0))
        return f.map { x, y ->
            val row = y % 4
            if (row in solid || row in dithered && (x + y) % 2 == 0) DARKEST else f[x, y]
        }
    }
}
