package com.egelon.digitalpet.shared.ui.retro

import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.egelon.digitalpet.core.content.LookDef
import com.egelon.digitalpet.core.content.ScreenDef
import com.egelon.digitalpet.core.content.ThemeDef
import com.egelon.digitalpet.core.pixel.PixelFont
import com.egelon.digitalpet.core.pixel.Sprite
import com.egelon.digitalpet.shared.GameContent

val MIN_TARGET = 48.dp

@Immutable
class RetroColors(theme: ThemeDef) {
    val background = colorOf(theme.background)
    val text = colorOf(theme.palette.text)
    val dim = colorOf(theme.palette.dim)
    val accent = colorOf(theme.palette.accent)
    val panel = colorOf(theme.palette.panel)
    val heart = colorOf(theme.palette.heart)
    val ambient = colorOf(theme.palette.ambient)
}

@Immutable
class RetroKit(
    val game: GameContent,
    val chosenLook: String?,
    val pixel: Int,
    val isRound: Boolean,
    val still: Boolean,
) {
    val colors = RetroColors(game.theme)
    val font: PixelFont get() = game.font

    fun text(key: String): String = game.text(key)

    fun icon(name: String): Sprite = game.content.icons.getValue(name)

    fun look(screen: ScreenDef): LookDef = game.look(screen, chosenLook)
}

val LocalRetro = staticCompositionLocalOf<RetroKit> { error("RetroScreen is missing") }

object PixelGrid {
    private const val LARGE_SHARE = 0.75f
    private val LARGEST = 4.dp
    private val LARGEST_WHEN_LARGE = 6.dp

    fun pixel(shortSidePx: Int, density: Float, gridSize: Int, large: Boolean): Int {
        val across = if (large) gridSize * LARGE_SHARE else gridSize.toFloat()
        val largest = (if (large) LARGEST_WHEN_LARGE else LARGEST).value * density
        return minOf(shortSidePx / across, largest).toInt().coerceAtLeast(1)
    }
}

@Composable
fun RetroScreen(
    game: GameContent,
    look: String?,
    largePixels: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxWithConstraintsScope.() -> Unit,
) {
    val round = LocalConfiguration.current.isScreenRound
    val density = LocalDensity.current.density
    val still = areAnimationsRemoved()
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .clip(if (round) CircleShape else RectangleShape)
            .background(colorOf(game.theme.background)),
        contentAlignment = Alignment.Center,
    ) {
        val pixel = PixelGrid.pixel(minOf(constraints.maxWidth, constraints.maxHeight), density, game.theme.gridSize, largePixels)
        val kit = remember(game, look, pixel, round, still) { RetroKit(game, look, pixel, round, still) }
        CompositionLocalProvider(LocalRetro provides kit) { content() }
    }
}

@Composable
fun pixels(count: Int): Dp = with(LocalDensity.current) { (LocalRetro.current.pixel * count).toDp() }

fun colorOf(hex: String): Color = Color(android.graphics.Color.parseColor(hex))

@Composable
private fun areAnimationsRemoved(): Boolean {
    val resolver = LocalContext.current.contentResolver
    val configuration = LocalConfiguration.current
    return remember(configuration) { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}
