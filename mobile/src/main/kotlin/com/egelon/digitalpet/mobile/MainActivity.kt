package com.egelon.digitalpet.mobile

import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.IntRect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import androidx.window.layout.WindowLayoutInfo
import com.egelon.digitalpet.shared.CallNotifier
import com.egelon.digitalpet.shared.ui.PetViewModel
import kotlinx.coroutines.flow.map

class MainActivity : ComponentActivity() {
    private var asked by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        volumeControlStream = AudioManager.STREAM_MUSIC
        if (savedInstanceState == null) asked = intent.getStringExtra(CallNotifier.OPEN)
        setContent {
            val hinges = remember { WindowInfoTracker.getOrCreate(this).windowLayoutInfo(this).map(::hingeOf) }
            val hinge by hinges.collectAsStateWithLifecycle(null)
            PhoneApp(PetViewModel.create(), hinge, asked) { asked = null }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        asked = intent.getStringExtra(CallNotifier.OPEN)
    }

    private fun hingeOf(info: WindowLayoutInfo): Hinge? =
        info.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull()?.let { fold ->
            Hinge(
                bounds = with(fold.bounds) { IntRect(left, top, right, bottom) },
                isVertical = fold.orientation == FoldingFeature.Orientation.VERTICAL,
                separates = fold.isSeparating || fold.state == FoldingFeature.State.HALF_OPENED,
            )
        }
}
