package com.egelon.digitalpet.core.pixel

import com.egelon.digitalpet.core.content.Content
import com.egelon.digitalpet.core.content.Pet
import com.egelon.digitalpet.core.content.RulesetDef
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.Stage

data class PixelRect(val left: Int, val top: Int, val width: Int, val height: Int) {
    val right: Int get() = left + width
    val bottom: Int get() = top + height

    fun contains(x: Float, y: Float): Boolean = x >= left && x < right && y >= top && y < bottom
}

enum class PreviewShot(val stage: Stage, val pose: String, val withPoop: Boolean) {
    CHILD(Stage.CHILD, Pet.IDLE, false),
    HAPPY_ADULT(Stage.ADULT, "happy", false),
    SAD_CHILD(Stage.CHILD, Pet.SAD, true),
}

class HomePicture(val frame: PixelFrame, val pet: PixelRect?, val poops: List<PixelRect>)

class HomeView(private val content: Content) {
    fun picture(s: PetState, timeMs: Long, withBubble: Boolean = false): HomePicture {
        val art = content.art(content.ruleset(s.rulesetId).screen)
        val unit = art.scale
        val frame = PixelFrame(art.screen.width, art.screen.height)
        val pet = content.pet(s.species)
        val resting = s.isAlive && (s.asleep || s.isPaused)
        fun prop(name: String): Sprite = art.prop(name).let { it[Math.floorMod(timeMs / SLOW_MS, it.size.toLong()).toInt()] }
        if (s.stage == Stage.DEAD) {
            val grave = prop(GRAVE)
            val body = if (pet.liesInState) art.pose(pet, Pet.DEAD, timeMs) else null
            val left = (frame.width - grave.width - (body?.width ?: 0)) / 2
            body?.let { frame.draw(it, left, frame.height - it.height) }
            frame.draw(grave, left + (body?.width ?: 0), frame.height - grave.height)
            return HomePicture(frame, null, emptyList())
        }
        if (s.isAlive && !s.lightsOn && !s.isPaused) {
            frame.fill(art.darkest)
            if (s.asleep) frame.draw(prop(SLEEP_MARK), SLEEP_X * unit, unit) { PixelFrame.inverted(it, art.screen.colors) }
            return HomePicture(frame, null, emptyList())
        }
        val poops = List(s.poops) { index -> poopRect(index, art) }
        val sprite = art.pose(pet, poseOf(s, resting), timeMs)
        val moving = s.isAlive && !resting && !s.sick
        val walk = if (moving) walk(timeMs, maxLeft(s, sprite, art, withBubble), unit) else Walk(restLeft(s, sprite, art, withBubble) * unit, false)
        val petRect = PixelRect(walk.left, frame.height - sprite.height, sprite.width, sprite.height)
        frame.draw(sprite, petRect.left, petRect.top, walk.mirrored)
        poops.forEach { frame.draw(prop(POOP), it.left, it.top) }
        if (resting) frame.draw(prop(SLEEP_MARK), petRect.right + unit, unit)
        if (s.sick && !withBubble && !resting) frame.draw(prop(SKULL), petRect.right + unit, unit)
        return HomePicture(frame, petRect, poops)
    }

    fun preview(ruleset: RulesetDef, shot: PreviewShot): PixelFrame {
        val art = content.art(ruleset.screen)
        val frame = PixelFrame(art.screen.width, art.screen.height)
        val sprite = art.pose(content.fallback(ruleset, shot.stage), shot.pose, 0)
        val poop = poopRect(0, art).takeIf { shot.withPoop }
        frame.draw(sprite, ((poop?.left ?: frame.width) - sprite.width) / 2, frame.height - sprite.height)
        poop?.let { frame.draw(art.prop(POOP).first(), it.left, it.top) }
        return frame
    }

    fun outline(s: PetState, darkest: Int): PixelFrame {
        val visible = s.copy(lightsOn = true, poops = 0)
        val source = picture(visible, 0).frame
        return source.map { x, y -> if (source[x, y] == darkest) 1 else 0 }
    }

    private fun poseOf(s: PetState, resting: Boolean): String = when {
        resting -> "sleep"
        s.sick -> "sick"
        s.isAlive && (s.hunger == 0 || s.happy == 0) -> Pet.SAD
        s.isAlive -> "walk"
        else -> Pet.IDLE
    }

    private class Walk(val left: Int, val mirrored: Boolean)

    private fun walk(timeMs: Long, maxLeft: Int, unit: Int): Walk {
        val leg = Math.floorDiv(timeMs, LEG_MS)
        val from = stop(leg - 1, maxLeft) * unit
        val to = stop(leg, maxLeft) * unit
        val walked = (Math.floorMod(timeMs, LEG_MS) * unit / STEP_MS).toInt()
        val left = if (to >= from) minOf(to, from + walked) else maxOf(to, from - walked)
        return Walk(left, to > from)
    }

    private fun stop(leg: Long, maxLeft: Int): Int {
        val mixed = (leg * -0x61c8864680b583ebL).let { it xor (it ushr 29) }
        return MIN_LEFT + Math.floorMod(mixed, (maxLeft - MIN_LEFT + 1).toLong()).toInt()
    }

    private fun maxLeft(s: PetState, sprite: Sprite, art: ScreenArt, withBubble: Boolean): Int {
        val free = when {
            withBubble -> art.columns - BUBBLE_COLUMNS
            s.poops == 0 -> art.columns - 1
            else -> art.columns - POOP_COLUMN * minOf(s.poops, 2)
        }
        return maxOf(MIN_LEFT, free - art.across(sprite))
    }

    private fun restLeft(s: PetState, sprite: Sprite, art: ScreenArt, withBubble: Boolean): Int =
        minOf((art.columns - art.across(sprite)) / 2, maxLeft(s, sprite, art, withBubble))

    private fun poopRect(index: Int, art: ScreenArt): PixelRect {
        val sprite = art.prop(POOP).first()
        val column = if (index < POOPS_IN_CORNER) index % 2 else 2
        val row = if (index < POOPS_IN_CORNER) index / 2 else index - POOPS_IN_CORNER
        val left = art.columns - POOP_COLUMN * (column + 1)
        val top = art.rows - (art.down(sprite) + 1) * (row + 1) + 1
        return PixelRect(left * art.scale, top * art.scale, sprite.width, sprite.height)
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
        val POSES = listOf(Pet.IDLE, "walk", "sleep", "sick", Pet.SAD)
        private const val POOPS_IN_CORNER = 6
        private const val SLEEP_X = 20
        private const val SLOW_MS = 500L
        private const val LEG_MS = 6000L
        private const val STEP_MS = 250L
    }
}
