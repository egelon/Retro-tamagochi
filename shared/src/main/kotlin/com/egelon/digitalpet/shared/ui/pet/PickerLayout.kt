package com.egelon.digitalpet.shared.ui.pet

import com.egelon.digitalpet.core.content.ScreenDef
import com.egelon.digitalpet.shared.ui.retro.LCD_BORDER
import com.egelon.digitalpet.shared.ui.retro.lcdPixelFor
import kotlin.math.hypot
import kotlin.math.sqrt

internal data class PickerLayout(val pixel: Int, val shift: Int) {
    companion object {
        fun of(
            width: Int, height: Int, isRound: Boolean, screen: ScreenDef, title: Int, button: Int, buttons: Int, gap: Int,
        ): PickerLayout {
            val largest = lcdPixelFor(width - 2 * gap, height - title - button - 4 * gap, screen)
            if (!isRound) return PickerLayout(largest, 0)
            val radius = width / 2f
            val bottom = sqrt(maxOf(0f, radius * radius - buttons * buttons / 4f)) - gap
            fun lcdTop(pixel: Int) = bottom - button - gap - (screen.height + 2 * LCD_BORDER) * pixel
            fun fits(pixel: Int): Boolean {
                val top = lcdTop(pixel)
                return hypot((screen.width + 2 * LCD_BORDER) * pixel / 2f, top) <= radius && top - 2 * gap - title >= -radius
            }
            val pixel = (largest downTo 1).firstOrNull(::fits) ?: 1
            val top = lcdTop(pixel) - gap - title
            return PickerLayout(pixel, ((top + bottom) / 2).toInt())
        }
    }
}
