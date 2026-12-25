package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.content.Pet
import com.egelon.digitalpet.core.content.ScreenDef
import com.egelon.digitalpet.core.pixel.PixelFrame
import com.egelon.digitalpet.core.pixel.Sprite

class GameCanvas(private val screen: ScreenDef, private val pet: Pet, private val sprites: Map<String, List<Sprite>>) {
    val width: Int get() = screen.width
    val height: Int get() = screen.height

    fun poseSize(pose: String): Pair<Int, Int> = pet.pose(pose).frameAt(0).let { it.width to it.height }

    fun spriteSize(name: String): Pair<Int, Int> = sprites.getValue(name).first().let { it.width to it.height }

    fun draw(paint: PixelFrame.() -> Unit): PixelFrame = PixelFrame(screen.width, screen.height).apply(paint)

    fun PixelFrame.pet(pose: String, ticks: Int, center: Int, mirrored: Boolean = false, lift: Int = 0) {
        val sprite = pet.pose(pose).frameAt(ticks * 1000L / MiniGame.TICKS_PER_SECOND)
        draw(sprite, center - sprite.width / 2, height - sprite.height - lift, mirrored)
    }

    fun PixelFrame.sprite(name: String, frame: Int, left: Int, top: Int, mirrored: Boolean = false) {
        draw(sprites.getValue(name)[frame], left, top, mirrored)
    }

    fun PixelFrame.rounds(outcomes: List<Boolean>, total: Int, left: Int = 0) {
        for (index in 0 until total) {
            val shade = when (outcomes.getOrNull(index)) {
                true -> 3
                false -> 1
                null -> continue
            }
            this[left + index * 2, 0] = shade
        }
    }

    fun PixelFrame.dots(count: Int, row: Int, shade: Int) = repeat(minOf(count, MOST_DOTS)) { index ->
        this[width - 1 - index * 2, row] = shade
    }

    companion object {
        private const val MOST_DOTS = 5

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
