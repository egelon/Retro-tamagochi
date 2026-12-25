package com.egelon.digitalpet.mobile

import androidx.compose.ui.unit.IntRect
import androidx.window.core.layout.WindowSizeClass
import androidx.window.core.layout.WindowSizeClass.Companion.HEIGHT_DP_MEDIUM_LOWER_BOUND
import androidx.window.core.layout.WindowSizeClass.Companion.WIDTH_DP_EXPANDED_LOWER_BOUND
import androidx.window.core.layout.WindowSizeClass.Companion.WIDTH_DP_MEDIUM_LOWER_BOUND

data class Hinge(val bounds: IntRect, val isVertical: Boolean, val separates: Boolean)

sealed interface PhoneLayout {
    data object Stacked : PhoneLayout
    data object SideBySide : PhoneLayout
    data class Tabletop(val hinge: IntRect) : PhoneLayout
    data class Book(val hinge: IntRect) : PhoneLayout

    companion object {
        fun of(size: WindowSizeClass, isWide: Boolean, holdsTwoPanes: Boolean, hinge: Hinge?): PhoneLayout = when {
            hinge != null && hinge.separates && hinge.isVertical -> Book(hinge.bounds)
            hinge != null && hinge.separates -> Tabletop(hinge.bounds)
            size.isWidthAtLeastBreakpoint(WIDTH_DP_EXPANDED_LOWER_BOUND) -> SideBySide
            !size.isHeightAtLeastBreakpoint(HEIGHT_DP_MEDIUM_LOWER_BOUND) && isWide && holdsTwoPanes -> SideBySide
            size.isWidthAtLeastBreakpoint(WIDTH_DP_MEDIUM_LOWER_BOUND) && isWide -> SideBySide
            else -> Stacked
        }
    }
}
