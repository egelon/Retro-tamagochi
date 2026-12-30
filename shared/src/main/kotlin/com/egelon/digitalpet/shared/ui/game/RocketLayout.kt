package com.egelon.digitalpet.shared.ui.game

import com.egelon.digitalpet.core.content.ScreenDef
import com.egelon.digitalpet.shared.ui.retro.LCD_BORDER
import com.egelon.digitalpet.shared.ui.retro.lcdPixelFor

internal data class RocketLayout(val pixel: Int, val buttonPx: Int, val isBeside: Boolean) {
    companion object {
        private const val BUTTON_SHARE = 0.25f

        fun of(width: Int, height: Int, isRound: Boolean, screen: ScreenDef, smallestButton: Int, largestButton: Int): RocketLayout {
            val button = if (isRound) smallestButton else (minOf(width, height) * BUTTON_SHARE).toInt().coerceIn(smallestButton, largestButton)
            val beside = lcdPixelFor(width - 2 * button, height, screen).let { if (isRound) minOf(it, inside(minOf(width, height), screen)) else it }
            val above = lcdPixelFor(width, height - button, screen)
            return if (isRound || beside >= above) RocketLayout(beside, button, true) else RocketLayout(above, button, false)
        }

        private fun inside(diameter: Int, screen: ScreenDef): Int {
            val across = screen.width + 2 * LCD_BORDER
            val down = screen.height + 2 * LCD_BORDER
            return (1..diameter).last { it == 1 || it * it * (across * across + down * down) <= diameter * diameter }
        }
    }
}
