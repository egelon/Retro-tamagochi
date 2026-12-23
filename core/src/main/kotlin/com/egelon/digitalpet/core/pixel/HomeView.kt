package com.egelon.digitalpet.core.pixel

import com.egelon.digitalpet.core.content.Content
import com.egelon.digitalpet.core.content.Pet
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.Stage

data class PixelRect(val left: Int, val top: Int, val width: Int, val height: Int) {
    val right: Int get() = left + width
    val bottom: Int get() = top + height

    fun contains(x: Float, y: Float): Boolean = x >= left && x < right && y >= top && y < bottom
}

class HomePicture(val frame: PixelFrame, val pet: PixelRect?, val poops: List<PixelRect>)

class HomeView(private val content: Content) {
    fun picture(s: PetState, timeMs: Long, withBubble: Boolean = false): HomePicture {
        val screen = content.screens.getValue(content.ruleset(s.rulesetId).screen)
        val frame = PixelFrame(screen.width, screen.height)
        val darkest = screen.colors - 1
        val pet = content.pet(s.species)
        val resting = s.isAlive && (s.asleep || s.isPaused)
        if (s.stage == Stage.DEAD) {
            return HomePicture(frame.apply { centered(this, prop(GRAVE, timeMs, SLOW_MS)) }, null, emptyList())
        }
        if (s.isAlive && !s.lightsOn && !s.isPaused) {
            frame.fill(darkest)
            if (s.asleep) frame.draw(prop(SLEEP_MARK, timeMs, SLOW_MS), SLEEP_X, 1) { darkest - it }
            return HomePicture(frame, null, emptyList())
        }
        val poops = List(s.poops) { index -> poopRect(index, prop(POOP, 0, SLOW_MS), frame) }
        val sprite = pet.pose(poseOf(s, resting)).frameAt(timeMs)
        val moving = s.isAlive && !resting && !s.sick
        val walk = if (moving) walk(timeMs, maxLeft(s, sprite, screen.width, withBubble)) else Walk(restLeft(s, sprite, screen.width, withBubble), false)
        val petRect = PixelRect(walk.left, screen.height - sprite.height, sprite.width, sprite.height)
        frame.draw(sprite, petRect.left, petRect.top, walk.mirrored)
        poops.forEach { frame.draw(prop(POOP, timeMs, SLOW_MS), it.left, it.top) }
        if (resting) frame.draw(prop(SLEEP_MARK, timeMs, SLOW_MS), petRect.right + 1, 1)
        if (s.sick && !withBubble && !resting) frame.draw(prop(SKULL, timeMs, SLOW_MS), petRect.right + 1, 1)
        return HomePicture(frame, petRect, poops)
    }

    fun outline(s: PetState, darkest: Int): PixelFrame {
        val visible = s.copy(lightsOn = true, poops = 0)
        val source = picture(visible, 0).frame
        return source.map { x, y -> if (source[x, y] == darkest) 1 else 0 }
    }

    private fun poseOf(s: PetState, resting: Boolean): String = when {
        resting -> "sleep"
        s.sick -> "sick"
        s.isAlive && (s.hunger == 0 || s.happy == 0) -> "sad"
        s.isAlive -> "walk"
        else -> Pet.IDLE
    }

    private class Walk(val left: Int, val mirrored: Boolean)

    private fun walk(timeMs: Long, maxLeft: Int): Walk {
        val leg = Math.floorDiv(timeMs, LEG_MS)
        val from = stop(leg - 1, maxLeft)
        val to = stop(leg, maxLeft)
        val walked = (Math.floorMod(timeMs, LEG_MS) / STEP_MS).toInt()
        val left = if (to >= from) minOf(to, from + walked) else maxOf(to, from - walked)
        return Walk(left, to > from)
    }

    private fun stop(leg: Long, maxLeft: Int): Int {
        val mixed = (leg * -0x61c8864680b583ebL).let { it xor (it ushr 29) }
        return MIN_LEFT + Math.floorMod(mixed, (maxLeft - MIN_LEFT + 1).toLong()).toInt()
    }

    private fun maxLeft(s: PetState, sprite: Sprite, width: Int, withBubble: Boolean): Int {
        val free = when {
            withBubble -> width - BUBBLE_COLUMNS
            s.poops == 0 -> width - 1
            else -> width - POOP_COLUMN * minOf(s.poops, 2)
        }
        return maxOf(MIN_LEFT, free - sprite.width)
    }

    private fun restLeft(s: PetState, sprite: Sprite, width: Int, withBubble: Boolean): Int =
        minOf((width - sprite.width) / 2, maxLeft(s, sprite, width, withBubble))

    private fun poopRect(index: Int, sprite: Sprite, frame: PixelFrame): PixelRect {
        val column = if (index < POOPS_IN_CORNER) index % 2 else 2
        val row = if (index < POOPS_IN_CORNER) index / 2 else index - POOPS_IN_CORNER
        val left = frame.width - POOP_COLUMN * (column + 1)
        val top = frame.height - (sprite.height + 1) * (row + 1) + 1
        return PixelRect(left, top, sprite.width, sprite.height)
    }

    private fun centered(frame: PixelFrame, sprite: Sprite) =
        frame.draw(sprite, (frame.width - sprite.width) / 2, frame.height - sprite.height)

    private fun prop(name: String, timeMs: Long, frameMs: Int): Sprite {
        val sheet = content.props.getValue(name)
        return sheet[Math.floorMod(timeMs / frameMs, sheet.size.toLong()).toInt()]
    }

    companion object {
        const val MIN_LEFT = 3
        const val POOP = "poop.sprite"
        const val SKULL = "skull.sprite"
        const val SLEEP_MARK = "z.sprite"
        const val GRAVE = "grave.sprite"
        const val POOP_COLUMN = 6
        const val BUBBLE_COLUMNS = 12
        val PROPS = listOf(POOP, SKULL, SLEEP_MARK, GRAVE)
        val POSES = listOf(Pet.IDLE, "walk", "sleep", "sick", "sad")
        private const val POOPS_IN_CORNER = 6
        private const val SLEEP_X = 20
        private const val SLOW_MS = 500
        private const val LEG_MS = 6000L
        private const val STEP_MS = 250L
    }
}
