package com.egelon.digitalpet.shared.ui.retro

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics

@Composable
fun PixelStepper(
    title: String,
    value: String,
    less: String,
    more: String,
    accept: String,
    modifier: Modifier = Modifier,
    onLess: () -> Unit,
    onMore: () -> Unit,
    onAccept: () -> Unit,
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(pixels(4)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PixelText(title, Modifier.semantics { heading() })
            PixelText(value, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, LocalRetro.current.colors.accent)
            Row(horizontalArrangement = Arrangement.spacedBy(pixels(2)), verticalAlignment = Alignment.CenterVertically) {
                PixelButton(less, icon = "minus", showsLabel = false, onClick = onLess)
                PixelButton(accept, icon = "check", showsLabel = false, onClick = onAccept)
                PixelButton(more, icon = "plus", showsLabel = false, onClick = onMore)
            }
        }
    }
}
