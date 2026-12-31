package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.content.Pet
import com.egelon.digitalpet.core.pixel.PixelFrame
import com.egelon.digitalpet.core.pixel.ScreenArt
import com.egelon.digitalpet.core.pixel.Sprite

class GamePicture(private val art: ScreenArt) {
    val frame = PixelFrame(art.screen.width, art.screen.height)

    operator fun set(x: Int, y: Int, shade: Int) {
        val color = art.shade(shade)
        for (down in 0 until art.scale) for (across in 0 until art.scale) frame[x * art.scale + across, y * art.scale + down] = color
    }

    fun draw(sprite: Sprite, left: Int, top: Int, mirrored: Boolean) =
        frame.draw(sprite, left * art.scale, top * art.scale, mirrored)

    fun drawStanding(sprite: Sprite, center: Int, lift: Int, mirrored: Boolean) =
        frame.draw(sprite, center * art.scale - sprite.width / 2, frame.height - sprite.height - lift * art.scale, mirrored)
}

class GameCanvas(private val gameId: String, private val art: ScreenArt, private val pet: Pet) {
    val width: Int get() = art.columns
    val height: Int get() = art.rows

    fun poseSize(pose: String): Pair<Int, Int> = sizeOf(art.pose(pet, pose, 0))

    fun spriteSize(name: String): Pair<Int, Int> = sizeOf(art.gameSprite(gameId, name).first())

    fun draw(paint: GamePicture.() -> Unit): PixelFrame = GamePicture(art).apply(paint).frame

    fun GamePicture.pet(pose: String, ticks: Int, center: Int, mirrored: Boolean = false, lift: Int = 0) =
        drawStanding(art.pose(pet, pose, ticks * 1000L / MiniGame.TICKS_PER_SECOND), center, lift, mirrored)

    fun GamePicture.sprite(name: String, frame: Int, left: Int, top: Int, mirrored: Boolean = false) =
        draw(art.gameSprite(gameId, name)[frame], left, top, mirrored)

    fun GamePicture.rounds(outcomes: List<Boolean>, total: Int, left: Int = 0) {
        for (index in 0 until total) {
            val shade = when (outcomes.getOrNull(index)) {
                true -> 3
                false -> 1
                null -> continue
            }
            this[left + index * 2, 0] = shade
        }
    }

    fun GamePicture.dots(count: Int, row: Int, shade: Int) = repeat(minOf(count, MOST_DOTS)) { index ->
        this[this@GameCanvas.width - 1 - index * 2, row] = shade
    }

    private fun sizeOf(sprite: Sprite): Pair<Int, Int> = art.across(sprite) to art.down(sprite)

    companion object {
        private const val MOST_DOTS = 5

        fun of(speciesId: String, setup: GameSetup): GameCanvas =
            GameCanvas(setup.gameId, setup.content.art(setup.screenId), setup.content.pet(speciesId))
    }
}
