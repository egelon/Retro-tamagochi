package com.egelon.digitalpet.core.content

import com.egelon.digitalpet.core.pixel.PixelFont
import com.egelon.digitalpet.core.pixel.Sprite
import java.security.MessageDigest
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

data class ContentProblem(val file: String, val path: String, val reason: String) {
    override fun toString(): String = "$file $path: $reason"
}

class ContentException(val problems: List<ContentProblem>) : Exception(problems.joinToString("\n"))

class LoadResult(val content: Content, val problems: List<ContentProblem>)

class ContentLoader(private val files: Map<String, String>) {
    private val problems = mutableListOf<ContentProblem>()

    fun load(): Content {
        val result = loadWithProblems()
        if (result.problems.isNotEmpty()) throw ContentException(result.problems)
        return result.content
    }

    fun loadWithProblems(): LoadResult {
        val screens = items("screens", ScreenDef.serializer()) { it.id }
        val petDefs = folders("pets", "pet.json", PetDef.serializer()) { it.id }
        val games = folders("games", "game.json", GameDef.serializer()) { it.id }
        val rulesets = items("rulesets", RulesetDef.serializer()) { it.id }
        val content = Content(
            rulesets = rulesets,
            pets = petDefs.mapValues { (_, def) -> pet(def, screens) },
            activities = items("activities", ActivityDef.serializer()) { it.id },
            games = games,
            needs = single("needs.json", MapSerializer(String.serializer(), NeedDef.serializer())) ?: emptyMap(),
            names = single("names.json", NamesDef.serializer())?.names ?: emptyList(),
            reactions = single(
                "reactions.json",
                MapSerializer(com.egelon.digitalpet.core.model.EventName.serializer(), ReactionDef.serializer()),
            ) ?: emptyMap(),
            scenes = items("scenes", SceneDef.serializer()) { it.id },
            props = sprites("props"),
            screens = screens,
            looks = items("looks", LookDef.serializer()) { it.id },
            sounds = items("sounds", SoundDef.serializer()) { it.id },
            strings = filesIn("strings", ".json").mapNotNull { file ->
                single(file, MapSerializer(String.serializer(), String.serializer()))
                    ?.let { file.substringAfterLast('/').removeSuffix(".json") to it }
            }.toMap(),
            icons = icons("icons"),
            fonts = fonts(),
            themes = items("themes", ThemeDef.serializer()) { it.id },
            gameSprites = games.mapValues { (id, _) -> sprites("games/${fileName(id)}") },
            redrawnPoses = screens.mapValues { (_, screen) ->
                petDefs.filterValues { it.screen == screen.basedOn?.screen }.mapValues { (_, def) -> redrawnPoses(def, screen) }
            },
            redrawnIcons = screens.mapValues { (id, def) -> icons("icons/${fileName(id)}", def.colors) },
            redrawnProps = screens.mapValues { (id, def) -> sprites("props/${fileName(id)}", def.colors) },
            redrawnGameSprites = screens.mapValues { (screen, def) ->
                games.mapValues { (id, _) -> sprites("games/${fileName(id)}/${fileName(screen)}", def.colors) }
            },
            hash = hash(files),
            packHashes = packHashes(),
            rulesetHashes = rulesets.mapValues { (id, _) -> hash(simulationFiles(id)) },
        )
        redrawnFolders(screens)
        return LoadResult(content, problems.toList())
    }

    private fun pet(def: PetDef, screens: Map<String, ScreenDef>): Pet {
        val folder = "pets/${fileName(def.id)}"
        val colors = screens[def.screen]?.colors ?: DEFAULT_COLORS
        val poses = def.poses.mapNotNull { (name, pose) ->
            val frames = pose.frames.mapIndexedNotNull { index, reference ->
                val path = "$.poses.$name.frames[$index]"
                val file = reference.substringBefore('#')
                val sheet = sprite("$folder/$file", colors, "$folder/pet.json", path)
                val number = reference.substringAfter('#', "0").toIntOrNull()
                val frame = number?.let { sheet?.getOrNull(it) }
                if (sheet != null && frame == null) problem("$folder/pet.json", path, "no frame \"$reference\"")
                frame
            }
            if (frames.isEmpty()) {
                problem("$folder/pet.json", "$.poses.$name.frames", "a pose needs at least one frame")
                null
            } else {
                name to Pose(frames, pose.frameMs.coerceAtLeast(1))
            }
        }.toMap()
        if (Pet.IDLE in poses) return Pet(def, poses)
        problem("$folder/pet.json", "$.poses", "a pet needs an \"idle\" pose")
        return Pet(def, poses + (Pet.IDLE to Pose(listOf(Sprite(1, 1, intArrayOf(Sprite.TRANSPARENT))), 1)))
    }

    private fun redrawnPoses(def: PetDef, screen: ScreenDef): Map<String, Pose> {
        val folder = "pets/${fileName(def.id)}/${fileName(screen.id)}"
        val sheets = sprites(folder, screen.colors)
        val used = def.poses.values.flatMap { it.frames }.map { it.substringBefore('#') }.toSet()
        (sheets.keys - used).forEach { problem("$folder/$it", "$", "there is no original with this name") }
        return def.poses.mapNotNull { (name, pose) ->
            val frames = pose.frames.mapNotNull { reference ->
                sheets[reference.substringBefore('#')]?.getOrNull(reference.substringAfter('#', "0").toIntOrNull() ?: 0)
            }
            if (frames.size == pose.frames.size) name to Pose(frames, pose.frameMs.coerceAtLeast(1)) else null
        }.toMap()
    }

    private fun icons(folder: String, colors: Int = DEFAULT_COLORS): Map<String, Sprite> =
        sprites(folder, colors).mapValues { it.value.first() }.mapKeys { it.key.removeSuffix(SPRITE) }

    private fun fonts(): Map<String, PixelFont> = items("fonts", FontDef.serializer()) { it.id }.mapNotNull { (id, def) ->
        val owner = "fonts/${fileName(id)}.json"
        val sheet = sprite("fonts/${def.sheet}", DEFAULT_COLORS, owner, "$.sheet") ?: return@mapNotNull null
        if (sheet.size != def.glyphs.length) {
            problem(owner, "$.glyphs", "${def.glyphs.length} glyphs named but the sheet has ${sheet.size} frames")
        }
        id to PixelFont(def, def.glyphs.toList().zip(sheet).toMap())
    }.toMap()

    private fun redrawnFolders(screens: Map<String, ScreenDef>) {
        val known = screens.values.filter { it.basedOn != null }.map { fileName(it.id) }
        files.keys.filter { it.endsWith(SPRITE) }.forEach { file ->
            val parts = file.split('/')
            val folder = when (parts.first()) {
                "props", "icons" -> parts.drop(1).dropLast(1)
                "games", "pets" -> parts.drop(2).dropLast(1)
                else -> emptyList()
            }
            if (folder.isNotEmpty() && folder.joinToString("/") !in known) problem(file, "$", "no screen based on another has this folder's name")
        }
    }

    private fun sprites(folder: String, colors: Int = DEFAULT_COLORS): Map<String, List<Sprite>> = filesIn(folder, SPRITE).mapNotNull { file ->
        sprite(file, colors, file, "$")?.let { file.substringAfterLast('/') to it }
    }.toMap()

    private fun sprite(file: String, colors: Int, owner: String, path: String): List<Sprite>? {
        val text = files[file]
        if (text == null) {
            problem(owner, path, "missing sprite file \"$file\"")
            return null
        }
        return try {
            SpriteParser.parse(text, colors)
        } catch (error: SpriteFormatException) {
            problem(file, "line ${error.line}", error.message.orEmpty())
            null
        }
    }

    private fun <T> items(folder: String, serializer: KSerializer<T>, id: (T) -> String): Map<String, T> =
        filesIn(folder, ".json").mapNotNull { file ->
            single(file, serializer)?.let { item ->
                checkName(file, file.substringAfterLast('/').removeSuffix(".json"), id(item))
                id(item) to item
            }
        }.toUniqueMap(folder)

    private fun <T> folders(folder: String, name: String, serializer: KSerializer<T>, id: (T) -> String): Map<String, T> =
        files.keys.filter { it.startsWith("$folder/") && it.endsWith("/$name") }.sorted().mapNotNull { file ->
            single(file, serializer)?.let { item ->
                checkName(file, file.removePrefix("$folder/").removeSuffix("/$name"), id(item))
                id(item) to item
            }
        }.toUniqueMap(folder)

    private fun <T> List<Pair<String, T>>.toUniqueMap(folder: String): Map<String, T> {
        groupBy { it.first }.filter { it.value.size > 1 }.keys.forEach { problem(folder, "$.id", "duplicate id \"$it\"") }
        return toMap()
    }

    private fun checkName(file: String, actual: String, id: String) {
        if (!ID.matches(id)) problem(file, "$.id", "\"$id\" is not of the form pack:name")
        if (actual != fileName(id)) problem(file, "$.id", "\"$id\" must live in \"${fileName(id)}\", not \"$actual\"")
    }

    private fun <T> single(file: String, serializer: KSerializer<T>): T? {
        val text = files[file]
        if (text == null) {
            problem(file, "$", "missing file")
            return null
        }
        return try {
            json.decodeFromString(serializer, text)
        } catch (error: SerializationException) {
            val message = error.message.orEmpty()
            val path = PATH.find(message)?.groupValues?.get(1)?.trimEnd('.', ',') ?: "$"
            problem(file, path, message.lineSequence().first())
            null
        } catch (error: IllegalArgumentException) {
            problem(file, "$", error.message.orEmpty())
            null
        }
    }

    private fun filesIn(folder: String, suffix: String): List<String> =
        files.keys.filter { it.startsWith("$folder/") && it.endsWith(suffix) && '/' !in it.removePrefix("$folder/") }.sorted()

    private fun packHashes(): Map<String, String> = files.entries
        .mapNotNull { entry -> packOf(entry.key)?.let { it to entry } }
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, entries) -> hash(entries.associate { it.key to it.value }) }

    private fun packOf(file: String): String? {
        val parts = file.split('/')
        if (parts.size < 2 || parts[0] !in PACK_FOLDERS) return null
        return parts[1].substringBefore('-')
    }

    private fun simulationFiles(rulesetId: String): Map<String, String> = files.filterKeys { file ->
        file == "rulesets/${fileName(rulesetId)}.json" ||
            file.startsWith("activities/") ||
            (file.startsWith("pets/") || file.startsWith("games/")) && file.endsWith(".json")
    }

    private fun hash(entries: Map<String, String>): String {
        val digest = MessageDigest.getInstance("SHA-256")
        entries.toSortedMap().forEach { (name, text) ->
            digest.update(name.encodeToByteArray())
            digest.update(0)
            digest.update(text.encodeToByteArray())
            digest.update(0)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun problem(file: String, path: String, reason: String) {
        problems += ContentProblem(file, path, reason)
    }

    companion object {
        const val DEFAULT_COLORS = 4
        private const val SPRITE = ".sprite"
        private val ID = Regex("[a-z0-9]+:[a-zA-Z0-9-]+")
        private val PATH = Regex("""at path:? (\S+)""")
        private val PACK_FOLDERS = setOf("rulesets", "pets", "activities", "games", "scenes", "screens", "looks", "sounds", "themes")

        @OptIn(ExperimentalSerializationApi::class)
        val json = Json {
            allowComments = true
            allowTrailingComma = true
        }

        fun fileName(id: String): String = id.replace(':', '-')
    }
}
