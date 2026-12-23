package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.content.Pet
import com.egelon.digitalpet.core.content.ScreenDef
import com.egelon.digitalpet.core.pixel.PixelFrame
import com.egelon.digitalpet.core.pixel.Sprite

class GameCanvas(private val screen: ScreenDef, private val pet: Pet, private val sprites: Map<String, List<Sprite>>) {
    val width: Int get() = screen.width

    fun draw(paint: PixelFrame.() -> Unit): PixelFrame = PixelFrame(screen.width, screen.height).apply(paint)

    fun PixelFrame.pet(pose: String, ticks: Int, center: Int, mirrored: Boolean = false) {
        val sprite = pet.pose(pose).frameAt(ticks * 1000L / MiniGame.TICKS_PER_SECOND)
        draw(sprite, center - sprite.width / 2, height - sprite.height, mirrored)
    }

    fun PixelFrame.sprite(name: String, frame: Int, left: Int, top: Int, mirrored: Boolean = false) {
        draw(sprites.getValue(name)[frame], left, top, mirrored)
    }

    fun PixelFrame.rounds(outcomes: List<Boolean>, total: Int) {
        for (index in 0 until total) {
            val shade = when (outcomes.getOrNull(index)) {
                true -> 3
                false -> 1
                null -> continue
            }
            this[index * 2, 0] = shade
        }
    }

    companion object {
        fun of(speciesId: String, setup: GameSetup): GameCanvas {
            val def = setup.content.games.getValue(setup.gameId)
            return GameCanvas(
                setup.content.screens.getValue(def.screen),
                setup.content.pet(speciesId),
                setup.content.gameSprites.getValue(setup.gameId),
            )
        }
    }
}
