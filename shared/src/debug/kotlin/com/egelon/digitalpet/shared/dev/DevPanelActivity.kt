package com.egelon.digitalpet.shared.dev

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.egelon.digitalpet.shared.appGraph
import com.egelon.digitalpet.shared.ui.retro.PixelList
import com.egelon.digitalpet.shared.ui.retro.RetroScreen
import kotlinx.coroutines.delay

class DevPanelActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val graph = appGraph
        val panel = DevPanel(applicationContext, graph)
        setContent { DevPanelScreen(panel) { finish() } }
    }

    @Composable
    private fun DevPanelScreen(panel: DevPanel, onClose: () -> Unit) {
        val graph = remember { appGraph }
        val game by graph.content.collectAsStateWithLifecycle()
        val snapshot by graph.repository.snapshot.collectAsStateWithLifecycle()
        val page by panel.page.collectAsStateWithLifecycle()
        val message by panel.message.collectAsStateWithLifecycle()
        LaunchedEffect(Unit) {
            while (true) {
                graph.repository.refresh()
                delay(REFRESH_MS)
            }
        }
        BackHandler { if (!panel.back()) onClose() }
        val content = game ?: return
        val shown = snapshot ?: return
        RetroScreen(content, null, largePixels = false) {
            key(page) {
                PixelList(
                    rows = panel.rows(content, shown),
                    title = panel.title(shown),
                    text = message.ifEmpty { null },
                    state = rememberLazyListState(),
                    padding = WindowInsets.safeDrawing.asPaddingValues(),
                )
            }
        }
    }

    private companion object {
        const val REFRESH_MS = 1_000L
    }
}
