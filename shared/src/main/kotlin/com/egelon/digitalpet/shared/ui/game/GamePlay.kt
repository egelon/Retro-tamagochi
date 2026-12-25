package com.egelon.digitalpet.shared.ui.game

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.egelon.digitalpet.core.catalog.GameInput
import com.egelon.digitalpet.core.content.GameCue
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

    fun tick(): GameCue? {
        val cue = session.tick()
        show()
        result = session.result
        return cue?.let(session.def.cues::get)
    }

    private fun show() {
        val next = session.frame()
        if (next != frame) frame = next
    }
}
