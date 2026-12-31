package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.pixel.PixelFrame

object Invert : ScreenEffect {
    override val id = "core:invert"
    override val colorCounts = setOf(4, 16)

    override fun apply(f: PixelFrame, progress: Float, colors: Int): PixelFrame = f.map { x, y -> PixelFrame.inverted(f[x, y], colors) }
}
