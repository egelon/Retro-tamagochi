package com.egelon.digitalpet.wear

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.wear.compose.foundation.AmbientMode
import androidx.wear.compose.foundation.AmbientTickEffect
import androidx.wear.compose.foundation.rememberAmbientModeManager
import com.egelon.digitalpet.shared.CallNotifier
import com.egelon.digitalpet.shared.ui.PetViewModel

class MainActivity : ComponentActivity() {
    private var asked by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) asked = intent.getStringExtra(CallNotifier.OPEN)
        setContent {
            val model = PetViewModel.create()
            val ambient = rememberAmbientModeManager()
            ambient.AmbientTickEffect { model.refresh() }
            WearApp(
                model = model,
                isAmbient = ambient.currentAmbientMode is AmbientMode.Ambient,
                asked = asked,
                onAnswered = { asked = null },
                onLeave = { moveTaskToBack(true) },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        asked = intent.getStringExtra(CallNotifier.OPEN)
    }
}
