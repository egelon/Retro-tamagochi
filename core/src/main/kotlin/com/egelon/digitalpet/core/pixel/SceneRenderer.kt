package com.egelon.digitalpet.core.pixel

import com.egelon.digitalpet.core.catalog.Catalog
import com.egelon.digitalpet.core.content.Content
import com.egelon.digitalpet.core.content.PetMoment
import com.egelon.digitalpet.core.content.SceneDef
import com.egelon.digitalpet.core.content.TrackDef

class SceneRenderer(private val content: Content, private val catalog: Catalog = Catalog) {
    fun frame(scene: SceneDef, species: String, speciesBefore: String, timeMs: Int, screenId: String = scene.screen): PixelFrame {
        val art = content.art(screenId)
        val stage = Stage(art, art.unitOf(scene.screen))
        return scene.tracks.fold(PixelFrame(art.screen.width, art.screen.height)) { frame, track ->
            val from = track.fromMs
            val to = track.toMs ?: scene.lengthMs
            if (timeMs < from || timeMs >= to) return@fold frame
            val progress = (timeMs - from).toFloat() / (to - from)
            draw(frame, stage, track, if (track.moment == PetMoment.BEFORE) speciesBefore else species, timeMs - from, progress)
        }
    }

    private class Stage(val art: ScreenArt, val unit: Int)

    private fun draw(frame: PixelFrame, stage: Stage, track: TrackDef, species: String, elapsedMs: Int, progress: Float): PixelFrame {
        val art = stage.art
        track.effect?.let { return catalog.screenEffect(it).apply(frame, progress, art.screen.colors) }
        val sprite = track.pet?.let { art.pose(content.pet(species), it, elapsedMs.toLong()) } ?: prop(art, track, elapsedMs)
        val start = track.at ?: ORIGIN
        val end = track.moveTo ?: start
        val left = start[0] * stage.unit + ((end[0] - start[0]) * stage.unit * progress).toInt()
        val top = start[1] * stage.unit + ((end[1] - start[1]) * stage.unit * progress).toInt()
        val cell = PET_CELL * art.scale
        val drop = if (track.pet != null) cell - sprite.height else 0
        val indent = if (track.pet != null) (cell - sprite.width) / 2 else 0
        return frame.copy().apply { draw(sprite, left + indent, top + drop) }
    }

    private fun prop(art: ScreenArt, track: TrackDef, elapsedMs: Int): Sprite {
        val sheet = art.prop(requireNotNull(track.prop))
        val order = track.frames ?: sheet.indices.toList()
        val frameMs = track.frameMs ?: return sheet[order.first()]
        return sheet[order[(elapsedMs / frameMs) % order.size]]
    }

    companion object {
        const val PET_CELL = 16
        private val ORIGIN = listOf(0, 0)
    }
}
