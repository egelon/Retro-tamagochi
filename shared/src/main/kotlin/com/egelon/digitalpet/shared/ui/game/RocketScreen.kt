package com.egelon.digitalpet.shared.ui.game

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.egelon.digitalpet.core.catalog.GameInput
import com.egelon.digitalpet.shared.ui.PetUi
import com.egelon.digitalpet.shared.ui.retro.LcdView
import com.egelon.digitalpet.shared.ui.retro.LocalRetro
import com.egelon.digitalpet.shared.ui.retro.MIN_TARGET
import com.egelon.digitalpet.shared.ui.retro.PixelIcon
import com.egelon.digitalpet.shared.ui.retro.drawPanel

private enum class Side(val icon: String, val label: String) {
    LEFT("left", "ui:left"),
    RIGHT("right", "ui:right"),
}

@Composable
internal fun RocketScreen(play: GamePlay, ui: PetUi, modifier: Modifier, onInput: (GameInput) -> Unit) {
    val screen = ui.game.content.screens.getValue(ui.game.content.games.getValue(play.gameId).screen)
    val isRound = LocalRetro.current.isRound
    val density = LocalDensity.current
    var pressed by remember { mutableStateOf(emptySet<Side>()) }
    val press by rememberUpdatedState { side: Side ->
        onInput(GameInput.Tap(if (side == Side.LEFT) 0 else screen.width - 1, screen.height - 1))
    }
    BoxWithConstraints(
        modifier.fillMaxSize().pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val changes = awaitPointerEvent().changes
                    fun sideOf(x: Float) = if (x < size.width / 2f) Side.LEFT else Side.RIGHT
                    changes.filter { it.changedToDown() }.forEach { press(sideOf(it.position.x)) }
                    pressed = changes.filter { it.pressed }.map { sideOf(it.position.x) }.toSet()
                }
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        val layout = with(density) {
            RocketLayout.of(constraints.maxWidth, constraints.maxHeight, isRound, screen, MIN_TARGET.roundToPx(), LARGEST_BUTTON.roundToPx())
        }
        val sky: @Composable () -> Unit = { LcdView(play.frame, screen, layout.pixel, ui.game.text(play.gameId)) }
        val button: @Composable (Side) -> Unit = { side ->
            SideButton(side, side in pressed, ui, Modifier.size(with(density) { layout.buttonPx.toDp() })) { press(side) }
        }
        if (layout.isBeside) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                button(Side.LEFT)
                sky()
                button(Side.RIGHT)
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                sky()
                Row {
                    Side.entries.forEach { side ->
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { button(side) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SideButton(side: Side, isPressed: Boolean, ui: PetUi, modifier: Modifier, onPress: () -> Unit) {
    val kit = LocalRetro.current
    val label = ui.game.text(side.label)
    Box(
        modifier
            .drawBehind {
                val gap = kit.pixel.toFloat()
                val color = if (isPressed) kit.colors.dim else kit.colors.panel
                drawPanel(gap, gap, size.width - 2 * gap, size.height - 2 * gap, kit.pixel, color)
            }
            .semantics {
                role = Role.Button
                contentDescription = label
                onClick {
                    onPress()
                    true
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        PixelIcon(side.icon, null)
    }
}

private val LARGEST_BUTTON = 112.dp
