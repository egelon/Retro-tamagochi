package com.egelon.digitalpet.shared.ui.retro

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.egelon.digitalpet.core.model.HEARTS
import com.egelon.digitalpet.core.model.Now
import com.egelon.digitalpet.core.model.minuteOfDay

private const val BLOCK_WIDTH = 4
private const val BLOCK_HEIGHT = 3
private const val MINUTES_PER_HOUR = 60
private const val HOURS_PER_HALF_DAY = 12

@Composable
fun PixelHearts(full: Int, label: String, modifier: Modifier = Modifier) {
    val kit = LocalRetro.current
    val heart = kit.icon("heart")
    val empty = kit.icon("heart-empty")
    val step = heart.width + 1
    Spacer(
        modifier
            .semantics { contentDescription = "$label $full/$HEARTS" }
            .size(pixels(step * HEARTS - 1), pixels(heart.height))
            .drawBehind {
                repeat(HEARTS) { index ->
                    val isFull = index < full
                    val color = if (isFull) kit.colors.heart else kit.colors.dim
                    drawSprite(if (isFull) heart else empty, index * step * kit.pixel.toFloat(), 0f, kit.pixel, color)
                }
            },
    )
}

@Composable
fun PixelBlocks(full: Int, total: Int, label: String, modifier: Modifier = Modifier) {
    val kit = LocalRetro.current
    val step = BLOCK_WIDTH + 1
    Spacer(
        modifier
            .semantics { contentDescription = "$label $full/$total" }
            .size(pixels(step * total - 1), pixels(BLOCK_HEIGHT))
            .drawBehind {
                repeat(total) { index ->
                    drawRect(
                        color = if (index < full) kit.colors.text else kit.colors.panel,
                        topLeft = Offset(index * step * kit.pixel.toFloat(), 0f),
                        size = Size(BLOCK_WIDTH * kit.pixel.toFloat(), size.height),
                    )
                }
            },
    )
}

@Composable
fun PixelClock(now: Now, modifier: Modifier = Modifier, color: Color = LocalRetro.current.colors.text) {
    PixelText(clockText(now, isFullDay()), modifier, color)
}

@Composable
fun isFullDay(): Boolean {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(configuration) { android.text.format.DateFormat.is24HourFormat(context) }
}

fun clockText(now: Now, fullDay: Boolean): String = timeText(minuteOfDay(now.epochMs, now.utcOffsetMinutes), fullDay)

fun timeText(minutes: Int, fullDay: Boolean): String {
    val hour = minutes / MINUTES_PER_HOUR
    val shown = if (fullDay) hour else (hour + HOURS_PER_HALF_DAY - 1) % HOURS_PER_HALF_DAY + 1
    return "%02d:%02d".format(java.util.Locale.ROOT, shown, minutes % MINUTES_PER_HOUR)
}
