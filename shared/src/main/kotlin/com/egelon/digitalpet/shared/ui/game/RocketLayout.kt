package com.egelon.digitalpet.shared.ui.game

import com.egelon.digitalpet.core.content.ScreenDef
import com.egelon.digitalpet.shared.ui.retro.lcdPixelFor

internal data class RocketLayout(val pixel: Int, val buttonPx: Int, val isBeside: Boolean) {
    companion object {
        private const val BUTTON_SHARE = 0.25f
        private const val ROUND_SHARE = 0.88f

        fun of(width: Int, height: Int, isRound: Boolean, screen: ScreenDef, smallestButton: Int, largestButton: Int): RocketLayout {
            if (isRound) {
                val pixel = lcdPixelFor((width * ROUND_SHARE).toInt(), height - 2 * smallestButton, screen)
                return RocketLayout(pixel, smallestButton, isBeside = false)
            }
            val button = (minOf(width, height) * BUTTON_SHARE).toInt().coerceIn(smallestButton, largestButton)
            val between = lcdPixelFor(width, height - 2 * button, screen)
            val beside = lcdPixelFor(width - button, height, screen)
            return RocketLayout(maxOf(between, beside), button, isBeside = beside > between)
        }
    }
}
