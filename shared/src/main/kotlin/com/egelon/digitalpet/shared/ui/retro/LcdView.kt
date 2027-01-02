package com.egelon.digitalpet.shared.ui.retro

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.egelon.digitalpet.core.content.ScreenDef
import com.egelon.digitalpet.core.pixel.PixelFrame

const val LCD_BORDER = 1

fun lcdPixelFor(maxWidthPx: Int, maxHeightPx: Int, screen: ScreenDef): Int =
    minOf(maxWidthPx / (screen.width + 2 * LCD_BORDER), maxHeightPx / (screen.height + 2 * LCD_BORDER)).coerceAtLeast(1)

@Composable
fun LcdView(
    frame: PixelFrame,
    screen: ScreenDef,
    pixel: Int,
    description: String,
    modifier: Modifier = Modifier,
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    val look = LocalRetro.current.look(screen)
    val painter = remember(screen, look) { LcdPainter(screen, look) }
    val glass = remember(painter) { Glass(screen) }
    val density = LocalDensity.current
    val width = with(density) { ((screen.width + 2 * LCD_BORDER) * pixel).toDp() }
    val height = with(density) { ((screen.height + 2 * LCD_BORDER) * pixel).toDp() }
    Box(
        modifier
            .size(width, height)
            .drawBehind {
                glass.show(frame, painter)
                val border = LCD_BORDER * pixel
                drawRect(painter.panel)
                drawImage(
                    image = glass.image,
                    dstOffset = IntOffset(border, border),
                    dstSize = IntSize(screen.width * pixel, screen.height * pixel),
                    filterQuality = FilterQuality.None,
                )
                painter.lines(screen.width, screen.height, pixel) { left, top, right, bottom, color ->
                    drawRect(color, Offset(border + left, border + top), Size(right - left, bottom - top))
                }
            },
    ) {
        Box(Modifier.matchParentSize().semantics { contentDescription = description })
        Box(
            Modifier
                .offset { IntOffset(LCD_BORDER * pixel, LCD_BORDER * pixel) }
                .size(with(density) { (screen.width * pixel).toDp() }, with(density) { (screen.height * pixel).toDp() }),
            content = overlay,
        )
    }
}

private class Glass(screen: ScreenDef) {
    private val dots = Bitmap.createBitmap(screen.width, screen.height, Bitmap.Config.ARGB_8888)
    val image = dots.asImageBitmap()
    private var shown: PixelFrame? = null

    fun show(frame: PixelFrame, painter: LcdPainter) {
        painter.fill(dots, frame, shown ?: frame)
        shown = frame
    }
}
