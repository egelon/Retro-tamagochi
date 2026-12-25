package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.pixel.PixelFrame

object Invert : ScreenEffect {
    override val id = "core:invert"
    override val colorCounts = setOf(4)
    private const val DARKEST = 3

    override fun apply(f: PixelFrame, progress: Float): PixelFrame = f.map { x, y -> DARKEST - f[x, y] }
}
