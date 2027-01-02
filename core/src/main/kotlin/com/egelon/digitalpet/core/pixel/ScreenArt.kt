package com.egelon.digitalpet.core.pixel

import com.egelon.digitalpet.core.content.Content
import com.egelon.digitalpet.core.content.Pet
import com.egelon.digitalpet.core.content.ScreenDef
import java.util.concurrent.ConcurrentHashMap

class ScreenArt(val screen: ScreenDef, private val content: Content) {
    private val basis = screen.basedOn
    private val base = basis?.let { content.screens[it.screen] } ?: screen
    private val enlarged = ConcurrentHashMap<Sprite, Sprite>()
    val scale: Int = maxOf(1, screen.width / base.width)
    val columns: Int = screen.width / scale
    val rows: Int = screen.height / scale
    val darkest: Int = screen.colors - 1

    fun shows(screenId: String): Boolean = screenId == screen.id || screenId == basis?.screen

    fun unitOf(screenId: String): Int = if (screenId == screen.id) 1 else scale

    fun shade(value: Int): Int = basis?.shades?.getOrNull(value) ?: value

    fun prop(name: String): List<Sprite> =
        content.redrawnProps[screen.id]?.get(name) ?: content.props.getValue(name).map(::fitted)

    fun icon(name: String): Sprite = content.redrawnIcons[screen.id]?.get(name) ?: fitted(content.icons.getValue(name))

    fun gameSprite(gameId: String, name: String): List<Sprite> =
        content.redrawnGameSprites[screen.id]?.get(gameId)?.get(name)
            ?: content.gameSprites.getValue(gameId).getValue(name).map(::fitted)

    fun pose(pet: Pet, name: String, timeMs: Long): Sprite {
        val redrawn = content.redrawnPoses[screen.id]?.get(pet.id)?.get(pet.poseName(name))
        return when (pet.def.screen) {
            screen.id -> pet.pose(name).frameAt(timeMs)
            basis?.screen -> redrawn?.frameAt(timeMs) ?: fitted(pet.pose(name).frameAt(timeMs))
            else -> NOTHING
        }
    }

    fun across(sprite: Sprite): Int = (sprite.width + scale - 1) / scale

    fun down(sprite: Sprite): Int = (sprite.height + scale - 1) / scale

    private fun fitted(sprite: Sprite): Sprite =
        if (basis == null) sprite else enlarged.getOrPut(sprite) { sprite.enlarged(scale, ::shade) }

    private companion object {
        val NOTHING = Sprite(1, 1, intArrayOf(Sprite.TRANSPARENT))
    }
}
