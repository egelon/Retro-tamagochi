package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.pixel.PixelFrame

object Shake : ScreenEffect {
    override val id = "core:shake"
    override val colorCounts = setOf(4, 16, 256)
    private const val SHAKES = 8

    override fun apply(f: PixelFrame, progress: Float, colors: Int): PixelFrame {
        val offset = if ((progress * SHAKES).toInt() % 2 == 0) 1 else -1
        return f.map { x, y -> if (x + offset in 0 until f.width) f[x + offset, y] else 0 }
    }
}
