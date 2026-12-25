package com.egelon.digitalpet.shared.ui.retro

import com.egelon.digitalpet.core.pixel.HomeView
import com.egelon.digitalpet.core.pixel.PixelRect
import com.egelon.digitalpet.shared.HomeLayoutKind
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class Spot(val x: Float, val y: Float)

data class Box(val left: Float, val top: Float, val width: Float, val height: Float) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height

    fun overlaps(other: Box): Boolean =
        left < other.right && other.left < right && top < other.bottom && other.top < bottom

    fun touchesCircle(center: Spot, radius: Float): Boolean =
        hypot(center.x - center.x.coerceIn(left, right), center.y - center.y.coerceIn(top, bottom)) < radius
}

class WatchFace(val width: Int, val height: Int, val density: Float, val isRound: Boolean) {
    val edge: Float = EDGE_DP * density
    val center = Spot(width / 2f, height / 2f)
    val radius: Float = minOf(width, height) / 2f
    val leftZone = Box(0f, 0f, width * LEFT_ZONE, height.toFloat())
    val topZone = Box(0f, 0f, width.toFloat(), height * TOP_ZONE)

    fun holds(box: Box): Boolean = if (isRound) {
        listOf(box.left, box.right).all { x ->
            listOf(box.top, box.bottom).all { y -> hypot(x - center.x, y - center.y) <= radius - edge }
        }
    } else {
        box.left >= edge && box.right <= width - edge && box.top >= edge && box.bottom <= height - edge
    }

    companion object {
        const val LEFT_ZONE = 0.2f
        const val TOP_ZONE = 0.08f
        private const val EDGE_DP = 5
    }
}

class StripShape(private val face: WatchFace, private val clock: Box, val radius: Float) {
    private val reach = face.radius - face.edge - radius
    private val angleStep = 2 * asin(minOf(1f, (radius + ANGLE_GAP) / reach))
    private val columnX = face.width - face.edge - radius
    val step: Float = if (face.isRound) angleStep * reach else 2 * radius + COLUMN_GAP
    val left: Float = (if (face.isRound) face.center.x + reach else columnX) - radius

    fun spot(offset: Float): Spot? = place(offset)?.takeUnless { clock.touchesCircle(it, radius) }

    private fun place(offset: Float): Spot? {
        if (face.isRound) {
            val angle = offset * angleStep
            if (abs(angle) > WIDEST_ANGLE) return null
            return Spot(face.center.x + reach * cos(angle), face.center.y + reach * sin(angle))
        }
        val y = face.center.y + offset * step
        return Spot(columnX, y).takeIf { y + radius <= face.height - face.edge && y - radius >= clock.bottom }
    }

    private companion object {
        const val ANGLE_GAP = 3f
        const val COLUMN_GAP = 6f
        const val WIDEST_ANGLE = (64 * PI / 180).toFloat()
    }
}

class HomeLayout private constructor(
    val lcd: Box,
    val lcdPixel: Int,
    val clock: Box,
    val strip: StripShape?,
    val care: Box?,
) {
    val fits: Boolean get() = lcdPixel > 0

    fun onGlass(rect: PixelRect): Box = Box(
        lcd.left + rect.left * lcdPixel,
        lcd.top + rect.top * lcdPixel,
        rect.width * lcdPixel.toFloat(),
        rect.height * lcdPixel.toFloat(),
    )

    companion object {
        private const val TARGET_DP = 48
        private const val CLOCK_TOP = 0.06f
        private const val STRIP_CENTER = 0.46f
        private const val PET_FIRST_CENTER = 0.42f
        private const val STRIP_GAP = 4f
        private const val LARGEST_LCD_PIXEL_DP = 8
        private const val FARTHEST_SHIFT = 0.34f

        fun of(
            kind: HomeLayoutKind,
            face: WatchFace,
            columns: Int,
            rows: Int,
            clockWidth: Int,
            clockHeight: Int,
            careWidth: Int,
        ): HomeLayout {
            val clock = Box((face.width - clockWidth) / 2f, face.height * CLOCK_TOP, clockWidth.toFloat(), clockHeight.toFloat())
            val radius = TARGET_DP * face.density / 2
            val strip = if (kind == HomeLayoutKind.STRIP) StripShape(face, clock, radius) else null
            val care = if (strip == null) careButton(face, careWidth.toFloat(), 2 * radius) else null
            for (pixel in (LARGEST_LCD_PIXEL_DP * face.density).toInt() downTo 1) {
                var shift = 0f
                while (shift <= (if (strip == null) 0f else face.width * FARTHEST_SHIFT)) {
                    val lcd = lcdAt(face, strip, pixel, columns, rows, shift)
                    if (isClear(face, lcd, pixel, columns, clock, strip, care)) return HomeLayout(lcd, pixel, clock, strip, care)
                    shift += STRIP_GAP
                }
            }
            return HomeLayout(lcdAt(face, strip, 1, columns, rows, 0f), 0, clock, strip, care)
        }

        private fun lcdAt(face: WatchFace, strip: StripShape?, pixel: Int, columns: Int, rows: Int, shift: Float): Box {
            val width = columns * pixel.toFloat()
            val height = rows * pixel.toFloat()
            val left = strip?.let { it.left - STRIP_GAP - pixel - width - shift } ?: ((face.width - width) / 2)
            val middle = face.height * if (strip == null) PET_FIRST_CENTER else STRIP_CENTER
            return Box(left.roundToInt().toFloat(), (middle - height / 2).roundToInt().toFloat(), width, height)
        }

        private fun careButton(face: WatchFace, width: Float, height: Float): Box {
            val halfWidth = (width - height) / 2
            val reach = face.radius - face.edge - height / 2
            val middle = if (face.isRound) {
                face.center.y + sqrt(maxOf(0f, reach * reach - halfWidth * halfWidth))
            } else {
                face.height - face.edge - height / 2
            }
            return Box((face.width - width) / 2, middle - height / 2, width, height)
        }

        private fun isClear(
            face: WatchFace,
            lcd: Box,
            pixel: Int,
            columns: Int,
            clock: Box,
            strip: StripShape?,
            care: Box?,
        ): Boolean {
            val glass = Box(lcd.left - pixel, lcd.top - pixel, lcd.width + 2 * pixel, lcd.height + 2 * pixel)
            val living = Box(
                lcd.left + HomeView.MIN_LEFT * pixel, lcd.top,
                (columns - HomeView.MIN_LEFT) * pixel.toFloat(), lcd.height,
            )
            val isStripClear = strip == null || (-STRIP_REACH..STRIP_REACH).none { index ->
                strip.spot(index.toFloat())?.let { glass.touchesCircle(it, strip.radius) } ?: false
            }
            return face.holds(glass) && !glass.overlaps(clock) && !(care?.let(glass::overlaps) ?: false) && isStripClear &&
                !living.overlaps(face.leftZone) && !living.overlaps(face.topZone)
        }

        private const val STRIP_REACH = 6
    }
}
