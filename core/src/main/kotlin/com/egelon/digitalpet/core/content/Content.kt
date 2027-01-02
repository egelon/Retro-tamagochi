package com.egelon.digitalpet.core.content

import com.egelon.digitalpet.core.model.Stage
import com.egelon.digitalpet.core.pixel.PixelFont
import com.egelon.digitalpet.core.pixel.ScreenArt
import com.egelon.digitalpet.core.pixel.Sprite

class Pose(val frames: List<Sprite>, val frameMs: Int) {
    fun frameAt(timeMs: Long): Sprite = frames[Math.floorMod(timeMs / frameMs, frames.size.toLong()).toInt()]
}

class Pet(val def: PetDef, val poses: Map<String, Pose>) {
    val id: String get() = def.id
    val isFinal: Boolean get() = def.evolvesTo.isEmpty()

    val liesInState: Boolean get() = DEAD in poses

    fun pose(name: String): Pose = poses.getValue(poseName(name))

    fun poseName(name: String): String = when {
        name in poses -> name
        name == DEAD && SAD in poses -> SAD
        else -> IDLE
    }

    companion object {
        const val IDLE = "idle"
        const val SAD = "sad"
        const val DEAD = "dead"
    }
}

sealed interface CareItem {
    val icon: String
    val order: Int

    data class Activity(val def: ActivityDef, val menu: ActivityMenu) : CareItem {
        override val icon get() = menu.icon
        override val order get() = menu.order
    }

    data class Game(val def: GameDef) : CareItem {
        override val icon get() = def.menu.icon
        override val order get() = def.menu.order
    }
}

data class CareGroup(val name: String, val icon: String, val items: List<CareItem>) {
    companion object {
        const val GAMES = "games"
    }
}

class Content(
    val rulesets: Map<String, RulesetDef>,
    val pets: Map<String, Pet>,
    val activities: Map<String, ActivityDef>,
    val games: Map<String, GameDef>,
    val needs: Map<String, NeedDef>,
    val names: List<String>,
    val reactions: Reactions,
    val scenes: Map<String, SceneDef>,
    val props: Map<String, List<Sprite>>,
    val screens: Map<String, ScreenDef>,
    val looks: Map<String, LookDef>,
    val sounds: Map<String, SoundDef>,
    val strings: Map<String, Map<String, String>>,
    val icons: Map<String, Sprite>,
    val fonts: Map<String, PixelFont>,
    val themes: Map<String, ThemeDef>,
    val gameSprites: Map<String, Map<String, List<Sprite>>>,
    val redrawnPoses: Map<String, Map<String, Map<String, Pose>>>,
    val redrawnIcons: Map<String, Map<String, Sprite>>,
    val redrawnProps: Map<String, Map<String, List<Sprite>>>,
    val redrawnGameSprites: Map<String, Map<String, Map<String, List<Sprite>>>>,
    val hash: String,
    val packHashes: Map<String, String>,
    val rulesetHashes: Map<String, String>,
) {
    private val replacements: Map<String, String> =
        pets.values.flatMap { pet -> pet.def.replaces.map { it to pet.id } }.toMap()

    private val arts: Map<String, ScreenArt> = screens.mapValues { ScreenArt(it.value, this) }

    fun ruleset(id: String): RulesetDef = rulesets.getValue(id)

    private val families by lazy { rulesets.mapValues { (_, def) -> reachable(def.start) } }

    fun art(screenId: String): ScreenArt = arts.getValue(screenId)

    fun grows(ruleset: RulesetDef, pet: Pet): Boolean = pet.id in families.getValue(ruleset.id)

    fun reachable(start: String): Set<String> {
        val seen = mutableSetOf<String>()
        val open = ArrayDeque(listOf(start))
        while (open.isNotEmpty()) {
            val pet = pets[open.removeFirst()] ?: continue
            if (seen.add(pet.id)) open += pet.def.evolvesTo.map { it.to }
        }
        return seen
    }

    fun pet(id: String): Pet = pets.getValue(id)

    fun resolvePet(id: String): Pet? = pets[id] ?: replacements[id]?.let(pets::get)

    fun fallback(ruleset: RulesetDef, stage: Stage): Pet =
        pet(ruleset.fallbacks[stage] ?: ruleset.fallbacks.getValue(Stage.ADULT))

    fun text(key: String, language: String = ENGLISH): String =
        strings[language]?.get(key) ?: strings[ENGLISH]?.get(key) ?: key

    fun careGroups(ruleset: RulesetDef): List<CareGroup> {
        val activityItems = activities.values
            .filter { it.id in ruleset.activities }
            .mapNotNull { def -> def.menu?.let { it.group to CareItem.Activity(def, it) } }
        val gameItems = games.values
            .filter { it.id in ruleset.games }
            .map { CareGroup.GAMES to CareItem.Game(it) }
        return (activityItems + gameItems)
            .groupBy({ it.first }, { it.second })
            .map { (name, items) -> items.sortedBy { it.order }.let { CareGroup(name, it.first().icon, it) } }
            .sortedBy { it.items.first().order }
    }

    companion object {
        const val ENGLISH = "en"
        const val DEFAULT_RULESET = "core:standard"
        const val DEFAULT_THEME = "classic:retro"
    }
}
