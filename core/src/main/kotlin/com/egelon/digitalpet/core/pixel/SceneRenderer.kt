package com.egelon.digitalpet.core.pixel

import com.egelon.digitalpet.core.catalog.Catalog
import com.egelon.digitalpet.core.content.Content
import com.egelon.digitalpet.core.content.PetMoment
import com.egelon.digitalpet.core.content.SceneDef
import com.egelon.digitalpet.core.content.TrackDef

class SceneRenderer(private val content: Content, private val catalog: Catalog = Catalog) {
    fun frame(scene: SceneDef, species: String, speciesBefore: String, timeMs: Int): PixelFrame {
        val screen = content.screens.getValue(scene.screen)
        return scene.tracks.fold(PixelFrame(screen.width, screen.height)) { frame, track ->
            val from = track.fromMs
            val to = track.toMs ?: scene.lengthMs
            if (timeMs < from || timeMs >= to) return@fold frame
            val progress = (timeMs - from).toFloat() / (to - from)
            draw(frame, track, if (track.moment == PetMoment.BEFORE) speciesBefore else species, timeMs - from, progress)
        }
    }

    fun lastFrame(scene: SceneDef, species: String, speciesBefore: String): PixelFrame =
        frame(scene, species, speciesBefore, scene.lengthMs - 1)

    private fun draw(frame: PixelFrame, track: TrackDef, species: String, elapsedMs: Int, progress: Float): PixelFrame {
        track.effect?.let { return catalog.screenEffect(it).apply(frame, progress) }
        val sprite = track.pet?.let { content.pet(species).pose(it).frameAt(elapsedMs.toLong()) } ?: prop(track, elapsedMs)
        val start = track.at ?: ORIGIN
        val end = track.moveTo ?: start
        val left = start[0] + ((end[0] - start[0]) * progress).toInt()
        val top = start[1] + ((end[1] - start[1]) * progress).toInt()
        val drop = if (track.pet != null) PET_CELL - sprite.height else 0
        val indent = if (track.pet != null) (PET_CELL - sprite.width) / 2 else 0
        return frame.copy().apply { draw(sprite, left + indent, top + drop) }
    }

    private fun prop(track: TrackDef, elapsedMs: Int): Sprite {
        val sheet = content.props.getValue(requireNotNull(track.prop))
        val order = track.frames ?: sheet.indices.toList()
        val frameMs = track.frameMs ?: return sheet[order.first()]
        return sheet[order[(elapsedMs / frameMs) % order.size]]
    }

    companion object {
        const val PET_CELL = 16
        private val ORIGIN = listOf(0, 0)
    }
}
