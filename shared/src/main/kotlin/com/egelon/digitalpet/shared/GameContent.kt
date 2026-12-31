package com.egelon.digitalpet.shared

import android.content.Context
import android.content.res.AssetManager
import com.egelon.digitalpet.core.content.Content
import com.egelon.digitalpet.core.content.ContentLoader
import com.egelon.digitalpet.core.content.LookDef
import com.egelon.digitalpet.core.content.ScreenDef
import com.egelon.digitalpet.core.content.ThemeDef
import com.egelon.digitalpet.core.content.Validator
import com.egelon.digitalpet.core.content.ContentException
import com.egelon.digitalpet.core.engine.Merge
import com.egelon.digitalpet.core.engine.PetSimulation
import com.egelon.digitalpet.core.engine.SaveCodec
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.pixel.HomeView
import com.egelon.digitalpet.core.pixel.PixelFont
import com.egelon.digitalpet.core.pixel.SceneRenderer
import com.egelon.digitalpet.core.pixel.ScreenArt
import java.io.File
import java.util.Locale

class GameContent(val content: Content, private val language: String = Locale.getDefault().language) {
    val simulation = PetSimulation(content)
    val merge = Merge(simulation)
    val codec = SaveCodec(content)
    val homeView = HomeView(content)
    val scenes = SceneRenderer(content)
    val theme: ThemeDef = content.themes.getValue(Content.DEFAULT_THEME)
    val font: PixelFont = content.fonts.getValue(theme.font)

    fun text(key: String): String = content.text(key, language)

    fun screenOf(state: PetState?): ScreenDef =
        content.screens.getValue(content.ruleset(state?.rulesetId ?: Content.DEFAULT_RULESET).screen)

    fun artOf(state: PetState?): ScreenArt = content.art(screenOf(state).id)

    fun look(screen: ScreenDef, chosen: String?): LookDef =
        content.looks[chosen] ?: content.looks.getValue(screen.defaultLook)

    companion object {
        private val ENTRIES = listOf(
            "activities", "fonts", "games", "icons", "looks", "names.json", "needs.json", "pets", "props",
            "reactions.json", "rulesets", "scenes", "screens", "sounds", "strings", "themes",
        )
        private const val OVERRIDE = "content-override"

        fun load(context: Context): GameContent {
            val override = context.filesDir.resolve(OVERRIDE)
            val files = if (BuildConfig.DEBUG && override.isDirectory) read(override) else read(context.assets)
            val content = ContentLoader(files).load()
            if (BuildConfig.DEBUG) {
                val problems = Validator(content).validate().errors
                if (problems.isNotEmpty()) throw ContentException(problems)
            }
            return GameContent(content)
        }

        fun read(folder: File): Map<String, String> = ENTRIES.map(folder::resolve)
            .flatMap { it.walkTopDown().filter(File::isFile) }
            .associate { it.relativeTo(folder).invariantSeparatorsPath to it.readText() }

        private fun read(assets: AssetManager): Map<String, String> = buildMap {
            fun visit(path: String) {
                val children = if ('.' in path.substringAfterLast('/')) emptyArray() else assets.list(path).orEmpty()
                if (children.isEmpty()) {
                    put(path, assets.open(path).use { it.readBytes().decodeToString() })
                } else {
                    children.forEach { visit("$path/$it") }
                }
            }
            ENTRIES.forEach(::visit)
        }
    }
}
