package com.egelon.digitalpet.shared.ui.game

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.egelon.digitalpet.core.catalog.GameInput
import com.egelon.digitalpet.core.engine.GameSession
import com.egelon.digitalpet.core.model.GameResult

@Stable
class GamePlay(val gameId: String, private val session: GameSession<*>) {
    var frame by mutableStateOf(session.frame())
        private set
    var result by mutableStateOf<GameResult?>(null)
        private set

    fun input(input: GameInput) {
        if (result == null) session.input(input)
        show()
    }

    fun tick() {
        session.tick()
        show()
        result = session.result
    }

    private fun show() {
        val next = session.frame()
        if (next != frame) frame = next
    }
}
