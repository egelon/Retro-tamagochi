package com.egelon.digitalpet.shared.ui.game

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.egelon.digitalpet.core.catalog.GameInput
import com.egelon.digitalpet.core.catalog.Rocket
import com.egelon.digitalpet.core.model.heartsOf
import com.egelon.digitalpet.shared.ui.PetUi
import com.egelon.digitalpet.shared.ui.PetViewModel
import com.egelon.digitalpet.shared.ui.retro.LCD_BORDER
import com.egelon.digitalpet.shared.ui.retro.LcdView
import com.egelon.digitalpet.shared.ui.retro.LocalRetro
import com.egelon.digitalpet.shared.ui.retro.PixelButton
import com.egelon.digitalpet.shared.ui.retro.PixelHearts
import com.egelon.digitalpet.shared.ui.retro.PixelText
import com.egelon.digitalpet.shared.ui.retro.lcdPixelFor
import com.egelon.digitalpet.shared.ui.retro.pixels

object GameUiOverrides {
    val screens: Map<String, @Composable (GamePlay, PetUi, Modifier, onInput: (GameInput) -> Unit) -> Unit> = mapOf(
        Rocket.id to { play, ui, modifier, onInput -> RocketScreen(play, ui, modifier, onInput) },
    )
}

@Composable
fun GameScreen(model: PetViewModel, ui: PetUi, modifier: Modifier = Modifier, onLeave: () -> Unit) {
    val play = model.gamePlay
    if (play == null) {
        LaunchedEffect(Unit) { onLeave() }
        return
    }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(play, owner) { owner.repeatOnLifecycle(Lifecycle.State.RESUMED) { model.runGame() } }
    val override = GameUiOverrides.screens[play.gameId]
    when {
        play.result != null -> ResultScreen(play, ui, modifier, onLeave)
        override != null -> override(play, ui, modifier, model::input)
        else -> GameCanvas(play, ui, modifier, model::input)
    }
}

@Composable
private fun GameCanvas(play: GamePlay, ui: PetUi, modifier: Modifier, onInput: (GameInput) -> Unit) {
    val screen = ui.game.content.screens.getValue(ui.game.content.games.getValue(play.gameId).screen)
    var glass by remember { mutableStateOf(Offset.Zero) }
    var root by remember { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val share = if (LocalRetro.current.isRound) ROUND_SHARE else 1f
        val pixel = lcdPixelFor((constraints.maxWidth * share).toInt(), (constraints.maxHeight * share).toInt(), screen)
        LcdView(
            frame = play.frame,
            screen = screen,
            pixel = pixel,
            description = ui.game.text(play.gameId),
            modifier = Modifier.onGloballyPositioned { glass = it.positionInRoot() },
        )
        Box(
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { root = it.positionInRoot() }
                .pointerInput(screen, pixel) {
                    detectTapGestures { touch ->
                        val spot = (root + touch - glass) / pixel.toFloat()
                        onInput(
                            GameInput.Tap(
                                (spot.x.toInt() - LCD_BORDER).coerceIn(0, screen.width - 1),
                                (spot.y.toInt() - LCD_BORDER).coerceIn(0, screen.height - 1),
                            ),
                        )
                    }
                },
        )
    }
}

@Composable
private fun ResultScreen(play: GamePlay, ui: PetUi, modifier: Modifier, onLeave: () -> Unit) {
    Column(
        modifier.fillMaxSize().padding(pixels(4)),
        verticalArrangement = Arrangement.spacedBy(pixels(4), Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PixelText(ui.game.text(play.gameId))
        PixelText("${ui.game.text("ui:score")} ${play.result?.score}", color = LocalRetro.current.colors.accent)
        PixelText(ui.game.text("ui:happy"), color = LocalRetro.current.colors.dim)
        PixelHearts(heartsOf(ui.snapshot.pet?.happy ?: 0), ui.game.text("ui:happy"))
        PixelButton(ui.game.text("ui:ok"), icon = "check", onClick = onLeave)
    }
}

private const val ROUND_SHARE = 0.88f
