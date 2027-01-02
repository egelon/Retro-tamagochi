package com.egelon.digitalpet.shared.dev

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import com.egelon.digitalpet.core.content.Content
import com.egelon.digitalpet.core.content.ContentLoader
import com.egelon.digitalpet.core.engine.PetSimulation
import com.egelon.digitalpet.core.model.Action
import com.egelon.digitalpet.core.model.Now
import com.egelon.digitalpet.core.model.Stage
import com.egelon.digitalpet.core.pixel.PixelFrame
import com.egelon.digitalpet.shared.BuildConfig
import com.egelon.digitalpet.shared.GameContent
import com.egelon.digitalpet.shared.ui.retro.LcdView
import com.egelon.digitalpet.shared.ui.retro.RetroScreen
import com.egelon.digitalpet.shared.ui.retro.lcdPixelFor
import java.io.File

object PreviewContent {
    val game: GameContent by lazy { GameContent(ContentLoader(GameContent.read(File(BuildConfig.CONTENT_DIR))).load()) }
}

class FramePreview(val name: String, val screen: String, val look: String?, val frame: PixelFrame)

class PoseProvider : PreviewParameterProvider<FramePreview> {
    override val values = PreviewContent.game.content.pets.values.asSequence().flatMap { pet ->
        pet.poses.map { (name, pose) ->
            val screen = PreviewContent.game.content.screens.getValue(pet.def.screen)
            val sprite = pose.frameAt(0)
            val frame = PixelFrame(screen.width, screen.height).apply {
                draw(sprite, (width - sprite.width) / 2, height - sprite.height)
            }
            FramePreview("${pet.id} $name", screen.id, null, frame)
        }
    }
}

class SceneProvider : PreviewParameterProvider<FramePreview> {
    override val values = PreviewContent.game.content.pets.keys.asSequence().flatMap { pet ->
        val screen = PreviewContent.game.content.pet(pet).def.screen
        PreviewContent.game.content.scenes.values.map { scene ->
            val frame = PreviewContent.game.scenes.frame(scene, pet, pet, scene.lengthMs / 2, screen)
            FramePreview("$pet ${scene.id}", screen, null, frame)
        }
    }
}

class GameProvider : PreviewParameterProvider<FramePreview> {
    override val values = PreviewContent.game.content.games.values.asSequence().flatMap { game ->
        val simulation = PetSimulation(PreviewContent.game.content)
        PreviewContent.game.content.rulesets.values.map { ruleset ->
            val egg = simulation.start(Action.NewEgg("PIP", "preview"), Now(0, 0), ruleset.id).state
            val pet = egg.copy(species = ruleset.fallbacks.getValue(Stage.CHILD))
            FramePreview("${game.id} ${ruleset.id}", ruleset.screen, null, simulation.startGame(game.id, pet).frame())
        }
    }
}

class LookProvider : PreviewParameterProvider<FramePreview> {
    override val values = PreviewContent.game.content.looks.keys.asSequence().map { look ->
        val screen = PreviewContent.game.content.ruleset(Content.DEFAULT_RULESET).screen
        val scene = PreviewContent.game.content.scenes.values.first()
        FramePreview(look, screen, look, PreviewContent.game.scenes.frame(scene, "classic:child", "classic:child", 0))
    }
}

@Preview(widthDp = 320, heightDp = 176)
@Composable
fun PosePreview(@PreviewParameter(PoseProvider::class, limit = Int.MAX_VALUE) preview: FramePreview) = Show(preview)

@Preview(widthDp = 320, heightDp = 176)
@Composable
fun ScenePreview(@PreviewParameter(SceneProvider::class, limit = Int.MAX_VALUE) preview: FramePreview) = Show(preview)

@Preview(widthDp = 320, heightDp = 176)
@Composable
fun GamePreview(@PreviewParameter(GameProvider::class) preview: FramePreview) = Show(preview)

@Preview(widthDp = 320, heightDp = 176)
@Composable
fun LookPreview(@PreviewParameter(LookProvider::class) preview: FramePreview) = Show(preview)

@Composable
private fun Show(preview: FramePreview) = RetroScreen(PreviewContent.game, preview.look, largePixels = false) {
    val screen = PreviewContent.game.content.screens.getValue(preview.screen)
    LcdView(preview.frame, screen, lcdPixelFor(constraints.maxWidth, constraints.maxHeight, screen), preview.name)
}
