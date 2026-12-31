package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.pixel.PixelFrame

object Flash : ScreenEffect {
    override val id = "core:flash"
    override val colorCounts = setOf(4, 16, 256)
    private const val BLINKS = 3

    override fun apply(f: PixelFrame, progress: Float, colors: Int): PixelFrame {
        val hidden = (progress * BLINKS * 2).toInt() % 2 == 0
        return if (hidden) PixelFrame(f.width, f.height) else f
    }
}
