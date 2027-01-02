package com.egelon.digitalpet.shared.ui.retro

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription

@Composable
fun PixelButton(
    label: String,
    modifier: Modifier = Modifier,
    icon: String? = null,
    value: String? = null,
    showsLabel: Boolean = true,
    onClick: () -> Unit,
) {
    val kit = LocalRetro.current
    val presses = remember { MutableInteractionSource() }
    val pressed by presses.collectIsPressedAsState()
    Row(
        modifier
            .defaultMinSize(minWidth = MIN_TARGET, minHeight = MIN_TARGET)
            .drawBehind {
                drawPanel(0f, 0f, size.width, size.height, kit.pixel, if (pressed) kit.colors.dim else kit.colors.panel)
            }
            .clickable(presses, indication = null, role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = label
                if (value != null) stateDescription = value
            }
            .padding(horizontal = pixels(if (showsLabel) 4 else 2), vertical = pixels(2)),
        horizontalArrangement = Arrangement.spacedBy(pixels(3), Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) PixelIcon(icon, null)
        if (showsLabel) PixelText(if (value == null) label else "$label\n$value", Modifier.weight(1f, fill = false).clearAndSetSemantics {})
    }
}
