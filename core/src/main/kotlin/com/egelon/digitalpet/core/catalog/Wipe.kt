package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.pixel.PixelFrame

object Wipe : ScreenEffect {
    override val id = "core:wipe"
    override val colorCounts = setOf(4)
    private const val BAND = 6
    private const val DARKEST = 3

    override fun apply(f: PixelFrame, progress: Float): PixelFrame {
        val shift = (progress * (f.width + BAND + 1)).toInt()
        return f.map { x, y ->
            val source = x + shift
            when {
                source < f.width -> f[source, y]
                source == f.width || source > f.width + BAND -> 0
                (source + y) % 3 == 0 -> DARKEST
                else -> 0
            }
        }
    }
}
