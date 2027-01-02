package com.egelon.digitalpet.core.content

import com.egelon.digitalpet.core.catalog.Catalog
import com.egelon.digitalpet.core.lang.Condition
import com.egelon.digitalpet.core.lang.Effect
import com.egelon.digitalpet.core.lang.Stats
import com.egelon.digitalpet.core.model.EventName
import com.egelon.digitalpet.core.model.METER_FULL
import com.egelon.digitalpet.core.model.Stage
import com.egelon.digitalpet.core.pixel.HomeView
import com.egelon.digitalpet.core.pixel.Sprite

class ValidationReport(val errors: List<ContentProblem>, val warnings: List<ContentProblem>)

class Validator(private val content: Content, private val catalog: Catalog = Catalog) {
    private val errors = mutableListOf<ContentProblem>()
    private val warnings = mutableListOf<ContentProblem>()
    private val variables = content.rulesets.values.flatMap { it.vars.keys }.toSet()

    private enum class Place { SIMULATION, REWARD, DISPLAY }

    fun validate(): ValidationReport {
        content.screens.values.forEach(::screen)
        content.looks.values.forEach(::look)
        content.pets.values.forEach(::pet)
        content.activities.values.forEach(::activity)
        content.games.values.forEach(::game)
        content.rulesets.values.forEach(::ruleset)
        content.scenes.values.forEach(::scene)
        content.sounds.values.forEach(::sound)
        content.themes.values.forEach(::theme)
        needs()
        reactions()
        icons()
        texts()
        names()
        homeProps()
        catalogUse()
        return ValidationReport(errors.toList(), warnings.toList())
    }

    private fun screen(screen: ScreenDef) {
        val file = "screens/${ContentLoader.fileName(screen.id)}.json"
        check(screen.colors in setOf(4, 16, 256), file, "$.colors") { "must be 4, 16 or 256" }
        check(screen.palette.size == screen.colors, file, "$.palette") { "needs one entry per colour" }
        screen.palette.forEachIndexed { index, color -> color(color, file, "$.palette[$index]") }
        check(screen.defaultLook in content.looks, file, "$.defaultLook") { "unknown look \"${screen.defaultLook}\"" }
        check(screen.width in 1..512 && screen.height in 1..512, file, "$") { "unreasonable size" }
        screen.basedOn?.let { basedOn(screen, it, file) }
    }

    private fun basedOn(screen: ScreenDef, basis: BasedOn, file: String) {
        val base = content.screens[basis.screen]
            ?: return error(file, "$.basedOn.screen", "unknown screen \"${basis.screen}\"")
        check(base.basedOn == null, file, "$.basedOn.screen") { "\"${base.id}\" is based on another screen itself" }
        val scale = screen.width / base.width
        check(scale >= 1 && screen.width == base.width * scale && screen.height == base.height * scale, file, "$.basedOn") {
            "must be a whole number of times larger than \"${base.id}\""
        }
        check(basis.shades.size == base.colors && basis.shades.all { it in 0 until screen.colors }, file, "$.basedOn.shades") {
            "needs a colour for each of the ${base.colors} colours of \"${base.id}\""
        }
        val folder = ContentLoader.fileName(screen.id)
        content.redrawnPoses[screen.id].orEmpty().forEach { (pet, poses) ->
            poses.forEach { (name, pose) ->
                redrawn(pose.frames, content.pet(pet).poses[name]?.frames, screen, scale, "pets/${ContentLoader.fileName(pet)}/$folder/$name")
            }
        }
        content.redrawnIcons[screen.id].orEmpty().forEach { (name, icon) ->
            redrawn(listOf(icon), content.icons[name]?.let(::listOf), screen, scale, "icons/$folder/$name.sprite")
        }
        content.redrawnProps[screen.id].orEmpty().forEach { (name, sheet) ->
            redrawn(sheet, content.props[name], screen, scale, "props/$folder/$name")
        }
        content.redrawnGameSprites[screen.id].orEmpty().forEach { (game, sheets) ->
            sheets.forEach { (name, sheet) ->
                redrawn(sheet, content.gameSprites[game]?.get(name), screen, scale, "games/${ContentLoader.fileName(game)}/$folder/$name")
            }
        }
    }

    private fun redrawn(sheet: List<Sprite>, original: List<Sprite>?, screen: ScreenDef, scale: Int, file: String) {
        if (original == null) return error(file, "$", "there is no original with this name")
        sprites(sheet, screen, file, "$")
        check(sheet.map { it.width to it.height } == original.map { it.width * scale to it.height * scale }, file, "$") {
            "needs the frames of the original at $scale times their size"
        }
    }

    private fun look(look: LookDef) {
        val file = "looks/${ContentLoader.fileName(look.id)}.json"
        color(look.tint.dark, file, "$.tint.dark")
        color(look.tint.light, file, "$.tint.light")
        listOf("tint.strength" to look.tint.strength, "ghosting" to look.ghosting, "scanlines" to look.scanlines)
            .forEach { (name, value) -> check(value in 0f..1f, file, "$.$name") { "must be between 0 and 1" } }
        check(look.dotGap in 0f..0.5f, file, "$.dotGap") { "must be between 0 and 0.5" }
    }

    private fun pet(pet: Pet) {
        val def = pet.def
        val file = "pets/${ContentLoader.fileName(pet.id)}/pet.json"
        val screen = content.screens[def.screen]
        check(screen != null, file, "$.screen") { "unknown screen \"${def.screen}\"" }
        check(def.stage != Stage.DEAD, file, "$.stage") { "a pet cannot start dead" }
        params(def, file)
        pet.poses.forEach { (name, pose) ->
            check(def.poses.getValue(name).frameMs > 0, file, "$.poses.$name.frameMs") { "must be positive" }
            val first = pose.frames.first()
            check(pose.frames.all { it.width == first.width && it.height == first.height }, file, "$.poses.$name") {
                "frames have different sizes"
            }
            screen?.let { sprites(pose.frames, it, file, "$.poses.$name") }
        }
        HomeView.POSES.filter { it !in pet.poses && def.stage != Stage.EGG }.forEach {
            warn(file, "$.poses", "no \"$it\" pose for the home view; it falls back to idle")
        }
        def.evolvesTo.forEachIndexed { index, row ->
            check(row.to in content.pets, file, "$.evolvesTo[$index].to") { "unknown pet \"${row.to}\"" }
            row.condition?.let { condition(it, file, "$.evolvesTo[$index].when", Place.SIMULATION) }
        }
        val open = def.evolvesTo.indexOfFirst { it.condition == null }
        check(def.evolvesTo.isEmpty() || open >= 0, file, "$.evolvesTo") { "needs a fallback row without a condition" }
        check(open < 0 || open == def.evolvesTo.lastIndex, file, "$.evolvesTo[${open + 1}]") {
            "unreachable: hidden behind an unconditional row"
        }
        check(def.stage == Stage.ADULT || def.evolvesTo.isNotEmpty(), file, "$.evolvesTo") { "only adults can be final" }
        def.replaces.forEachIndexed { index, old ->
            check(old !in content.pets, file, "$.replaces[$index]") { "\"$old\" still exists" }
        }
    }

    private fun params(def: PetDef, file: String) {
        val params = def.params
        fun range(name: String, value: Int, allowed: IntRange) =
            check(value in allowed, file, "$.params.$name") { "must be between ${allowed.first} and ${allowed.last}" }
        range("wakesLater", params.wakesLater, 0..MOST_ASLEEP)
        range("sleepsEarlier", params.sleepsEarlier, 0..MOST_ASLEEP - params.wakesLater.coerceIn(0, MOST_ASLEEP))
        val lightsWindow = content.rulesets.values.maxOfOrNull { it.globals.lightsWindow } ?: 0
        check(def.stage == Stage.EGG || def.stage == Stage.BABY || params.sleepsEarlier >= lightsWindow, file, "$.params.sleepsEarlier") {
            "must be at least the $lightsWindow minutes of \"lightsWindow\""
        }
        range("hungerInterval", params.hungerInterval, 1..1440)
        range("happyInterval", params.happyInterval, 1..1440)
        range("sicknessTime", params.sicknessTime, 1..9999)
        range("medicineDoses", params.medicineDoses, 1..9)
        range("minWeight", params.minWeight, 0..99)
        range("maxWeight", params.maxWeight, params.minWeight..99)
        range("evolutionTime", params.evolutionTime, 1..9999)
        range("disciplineCountdown", params.disciplineCountdown, 1..99)
        range("initialDiscipline", params.initialDiscipline, 0..METER_FULL)
        range("gameThreshold", params.gameThreshold, 0..METER_FULL)
        range("gameDelayWin", params.gameDelayWin, 1..9)
        range("gameDelayLoss", params.gameDelayLoss, 1..9)
        range("bitesPerMeal", params.bitesPerMeal, 1..9)
    }

    private fun activity(def: ActivityDef) {
        val file = "activities/${ContentLoader.fileName(def.id)}.json"
        check((def.effects == null) != (def.code == null), file, "$") { "needs either \"effects\" or \"code\"" }
        def.code?.let { id -> check(catalog.activities.any { it.id == id }, file, "$.code") { "\"$id\" is not in the catalog" } }
        def.effects?.let { effects(it, file, "$.effects", Place.SIMULATION) }
        def.refuseIf?.let { condition(it, file, "$.refuseIf", Place.SIMULATION) }
        def.menu?.let { icon(it.icon, file, "$.menu.icon") }
        check(def.gesture == null || def.menu != null, file, "$.gesture") { "an activity with a gesture needs a menu entry" }
        check(def.scene.isNotEmpty() && def.scene.indexOfFirst { it.condition == null } == def.scene.lastIndex, file, "$.scene") {
            "only the last row, and always the last row, has no condition"
        }
        def.scene.forEachIndexed { index, row ->
            row.condition?.let { condition(it, file, "$.scene[$index].when", Place.DISPLAY) }
            sceneId(row.scene, file, "$.scene[$index].scene")
        }
        def.gesture?.let { gesture ->
            check(content.activities.values.count { it.gesture == gesture } == 1, file, "$.gesture") { "used by more than one activity" }
        }
    }

    private fun game(def: GameDef) {
        val file = "games/${ContentLoader.fileName(def.id)}/game.json"
        check(catalog.games.any { it.id == def.logic }, file, "$.logic") { "\"${def.logic}\" is not in the catalog" }
        check(GameInputKind.TAP in def.inputs, file, "$.inputs") { "\"tap\" is mandatory" }
        icon(def.menu.icon, file, "$.menu.icon")
        val screen = content.screens[def.screen]
        check(screen != null, file, "$.screen") { "unknown screen \"${def.screen}\"" }
        def.refuseIf?.let { condition(it, file, "$.refuseIf", Place.SIMULATION) }
        effects(def.rewards, file, "$.rewards", Place.REWARD)
        val raised = catalog.games.firstOrNull { it.id == def.logic }?.cues.orEmpty()
        check(def.cues.keys == raised, file, "$.cues") { "must name exactly the cues of the game: $raised" }
        def.cues.forEach { (name, cue) ->
            cue.sound?.let { check(it in content.sounds, file, "$.cues.$name.sound") { "unknown sound \"$it\"" } }
        }
        screen?.let { content.gameSprites[def.id].orEmpty().forEach { (name, sheet) -> sprites(sheet, it, file, name) } }
    }

    private fun ruleset(def: RulesetDef) {
        val file = "rulesets/${ContentLoader.fileName(def.id)}.json"
        def.minuteRules.forEachIndexed { index, id ->
            check(catalog.minuteRules.any { it.id == id }, file, "$.minuteRules[$index]") { "\"$id\" is not in the catalog" }
        }
        def.schedulerChecks.forEachIndexed { index, id ->
            check(catalog.schedulerChecks.any { it.id == id }, file, "$.schedulerChecks[$index]") { "\"$id\" is not in the catalog" }
        }
        english(def.id, file, "$.id")
        def.vars.forEach { (name, variable) ->
            check(name !in Stats.stats && name !in Stats.flags, file, "$.vars.$name") { "is already a built-in name" }
            check(variable.default in 0..variable.max, file, "$.vars.$name.default") { "must be between 0 and max" }
        }
        check(def.screen in content.screens, file, "$.screen") { "unknown screen \"${def.screen}\"" }
        val start = content.pets[def.start]
        check(start?.def?.stage == Stage.EGG, file, "$.start") { "must name an EGG pet" }
        (Stage.entries - Stage.DEAD).forEach { stage ->
            check(content.pets[def.fallbacks[stage]]?.def?.stage == stage, file, "$.fallbacks.$stage") { "must name a $stage pet" }
        }
        val reached = content.reachable(def.start)
        reached.map(content::pet).forEach { screens(it.def.screen, def, "pets/${ContentLoader.fileName(it.id)}/pet.json") }
        selected(def.activities, content.activities.keys, file, "$.activities").forEach { id ->
            content.activities.getValue(id).scene.mapNotNull { content.scenes[it.scene] }
                .forEach { screens(it.screen, def, "scenes/${ContentLoader.fileName(it.id)}.json") }
        }
        selected(def.games, content.games.keys, file, "$.games").forEach { id ->
            screens(content.games.getValue(id).screen, def, "games/${ContentLoader.fileName(id)}/game.json")
        }
        val allReached = content.rulesets.values.flatMap { content.reachable(it.start) }.toSet()
        content.pets.keys.filter { it !in allReached }.forEach {
            error("pets/${ContentLoader.fileName(it)}/pet.json", "$.id", "not reachable from any ruleset's start")
        }
    }

    private fun selected(selection: Selection, known: Set<String>, file: String, path: String): Set<String> {
        if (selection is Selection.Only) {
            selection.ids.filter { it !in known }.forEach { error(file, path, "unknown id \"$it\"") }
        }
        return known.filter { it in selection }.toSet()
    }

    private fun screens(actual: String, ruleset: RulesetDef, file: String) =
        check(ruleset.screen !in content.screens || content.art(ruleset.screen).shows(actual), file, "$.screen") { "${ruleset.id} is played on \"${ruleset.screen}\"" }

    private fun scene(def: SceneDef) {
        val file = "scenes/${ContentLoader.fileName(def.id)}.json"
        val screen = content.screens[def.screen]
        check(screen != null, file, "$.screen") { "unknown screen \"${def.screen}\"" }
        check(def.lengthMs > 0, file, "$.lengthMs") { "must be positive" }
        def.tracks.forEachIndexed { index, track ->
            val path = "$.tracks[$index]"
            check(listOfNotNull(track.pet, track.prop, track.effect).size == 1, file, path) {
                "needs exactly one of \"pet\", \"prop\" or \"effect\""
            }
            val to = track.toMs ?: def.lengthMs
            check(track.fromMs in 0 until to && to <= def.lengthMs, file, path) { "must stay inside the scene's length" }
            check((track.at?.size ?: 2) == 2, file, "$path.at") { "must be [x, y]" }
            check((track.moveTo?.size ?: 2) == 2, file, "$path.moveTo") { "must be [x, y]" }
            check(track.pet != null || track.moment == null, file, "$path.as") { "only a pet can be drawn as before" }
            track.pet?.let { scenePose(it, file, path) }
            track.prop?.let { sceneProp(it, track, screen, file, path) }
            track.effect?.let { sceneEffect(it, screen, file, path) }
        }
    }

    private fun scenePose(pose: String, file: String, path: String) {
        val drawn = content.pets.values.filter { it.def.stage != Stage.EGG }
        check(drawn.any { pose in it.poses }, file, "$path.pet") { "no pet has a \"$pose\" pose" }
        drawn.filter { pose !in it.poses && pose != Pet.DEAD }.forEach {
            warn("pets/${ContentLoader.fileName(it.id)}/pet.json", "$.poses", "no \"$pose\" pose for $file; it falls back to idle")
        }
    }

    private fun sceneProp(name: String, track: TrackDef, screen: ScreenDef?, file: String, path: String) {
        val sheet = content.props[name] ?: return error(file, "$path.prop", "unknown prop \"$name\"")
        screen?.let { sprites(sheet, it, "props/$name", "$") }
        track.frames.orEmpty().forEach { check(it in sheet.indices, file, "$path.frames") { "\"$name\" has no frame $it" } }
        check((track.frameMs ?: 1) > 0, file, "$path.frameMs") { "must be positive" }
    }

    private fun sceneEffect(id: String, screen: ScreenDef?, file: String, path: String) {
        val effect = catalog.screenEffects.firstOrNull { it.id == id }
            ?: return error(file, "$path.effect", "\"$id\" is not in the catalog")
        content.screens.values.filter { it.id == screen?.id || it.basedOn?.screen == screen?.id }.forEach { shown ->
            check(shown.colors in effect.colorCounts, file, "$path.effect") { "\"$id\" does not support ${shown.colors} colours" }
        }
    }

    private fun sound(def: SoundDef) {
        val file = "sounds/${ContentLoader.fileName(def.id)}.json"
        check(def.notes.isNotEmpty(), file, "$.notes") { "needs at least one note" }
        def.notes.forEachIndexed { index, note ->
            check(note.pitch == Pitch.REST || Pitch.hertz(note.pitch) != null, file, "$.notes[$index][0]") { "unknown pitch \"${note.pitch}\"" }
            check(note.lengthMs in 1..5000, file, "$.notes[$index][1]") { "must be between 1 and 5000 ms" }
        }
    }

    private fun theme(def: ThemeDef) {
        val file = "themes/${ContentLoader.fileName(def.id)}.json"
        check(def.gridSize in 32..256, file, "$.gridSize") { "must be between 32 and 256" }
        check(def.font in content.fonts, file, "$.font") { "unknown font \"${def.font}\"" }
        color(def.background, file, "$.background")
        with(def.palette) {
            mapOf("text" to text, "dim" to dim, "accent" to accent, "panel" to panel, "heart" to heart, "ambient" to ambient)
                .forEach { (name, value) -> color(value, file, "$.palette.$name") }
        }
    }

    private fun needs() = content.needs.forEach { (name, need) ->
        val file = "needs.json"
        condition(need.condition, file, "$.$name.when", Place.DISPLAY)
        icon(need.icon, file, "$.$name.icon")
        need.quickActions.forEachIndexed { index, id ->
            check(id in content.activities, file, "$.$name.quickActions[$index]") { "unknown activity \"$id\"" }
        }
        check(need.open == null || need.open in OPENABLE, file, "$.$name.open") { "unknown screen \"${need.open}\"" }
        check(need.quickActions.isNotEmpty() || need.open != null, file, "$.$name") { "needs \"quickActions\" or \"open\"" }
        english("need:$name", file, "$.$name")
        need.notify?.let { english(it, file, "$.$name.notify") }
    }

    private fun reactions() {
        val file = "reactions.json"
        content.reactions.forEach { (event, reaction) ->
            reaction.sound?.let { check(it in content.sounds, file, "$.$event.sound") { "unknown sound \"$it\"" } }
            reaction.scene?.let { sceneId(it, file, "$.$event.scene") }
        }
        EventName.entries.filter { it !in content.reactions }.forEach { warn(file, "$", "no reaction for $it") }
    }

    private fun icons() = content.icons.forEach { (name, sprite) ->
        check(sprite.width <= ICON_SLOT && sprite.height <= ICON_SLOT, "icons/$name.sprite", "$") {
            "${sprite.width}x${sprite.height} does not fit the ${ICON_SLOT}x$ICON_SLOT slot"
        }
    }

    private fun texts() {
        content.pets.keys.forEach { english(it, "pets/${ContentLoader.fileName(it)}/pet.json", "$.id") }
        content.activities.values.forEach { def ->
            val file = "activities/${ContentLoader.fileName(def.id)}.json"
            english(def.id, file, "$.id")
            def.menu?.let { english("group:${it.group}", file, "$.menu.group") }
        }
        content.games.keys.forEach { english(it, "games/${ContentLoader.fileName(it)}/game.json", "$.id") }
        if (content.games.isNotEmpty()) english("group:${CareGroup.GAMES}", "strings/en.json", "$")
        content.rulesets.values.map { it.screen }.distinct().forEach { english(it, "screens/${ContentLoader.fileName(it)}.json", "$.id") }
        content.looks.keys.forEach { english(it, "looks/${ContentLoader.fileName(it)}.json", "$.id") }
        content.strings.forEach { (language, texts) ->
            texts.forEach { (key, text) ->
                content.fonts.forEach { (font, glyphs) ->
                    val missing = glyphs.missing(text)
                    check(missing.isEmpty(), "strings/$language.json", "$.$key") { "$font has no glyph for $missing" }
                }
            }
        }
    }

    private fun names() {
        val file = "names.json"
        check(content.names.isNotEmpty(), file, "$.names") { "needs at least one name" }
        content.names.forEachIndexed { index, name ->
            check(NAME.matches(name), file, "$.names[$index]") { "\"$name\" is not three letters A-Z" }
            check(content.fonts.values.all { it.missing(name).isEmpty() }, file, "$.names[$index]") { "a letter is missing from the font" }
        }
        content.names.groupBy { it }.filter { it.value.size > 1 }.keys.forEach { error(file, "$.names", "duplicate name \"$it\"") }
    }

    private fun homeProps() = HomeView.PROPS.forEach {
        check(it in content.props, "props/$it", "$") { "the home view needs this prop" }
    }

    private fun catalogUse() {
        val rulesets = content.rulesets.values
        val conditions = mutableSetOf<String>()
        val effects = mutableSetOf<String>()
        content.pets.values.flatMap { it.def.evolvesTo }.mapNotNull { it.condition }.forEach { collect(it, conditions) }
        content.activities.values.forEach { def ->
            def.refuseIf?.let { collect(it, conditions) }
            def.effects.orEmpty().forEach { collect(it, conditions, effects) }
            def.scene.mapNotNull { it.condition }.forEach { collect(it, conditions) }
        }
        content.games.values.forEach { def ->
            def.refuseIf?.let { collect(it, conditions) }
            def.rewards.forEach { collect(it, conditions, effects) }
        }
        content.needs.values.forEach { collect(it.condition, conditions) }
        val used = rulesets.flatMap { it.minuteRules + it.schedulerChecks } +
            content.activities.values.mapNotNull { it.code } +
            content.games.values.map { it.logic } +
            content.scenes.values.flatMap { scene -> scene.tracks.mapNotNull { it.effect } } +
            conditions + effects
        val known = with(catalog) {
            minuteRules + schedulerChecks + activities + games + this.conditions + this.effects + screenEffects
        }
        known.map { it.id }.filter { it !in used }.forEach { warn("Catalog.kt", it, "no content uses this code block") }
    }

    private fun collect(condition: Condition, ids: MutableSet<String>) {
        when (condition) {
            is Condition.Custom -> ids += condition.id
            is Condition.All -> condition.of.forEach { collect(it, ids) }
            is Condition.AnyOf -> condition.of.forEach { collect(it, ids) }
            is Condition.Not -> collect(condition.of, ids)
            else -> Unit
        }
    }

    private fun collect(effect: Effect, conditions: MutableSet<String>, effects: MutableSet<String>) {
        when (effect) {
            is Effect.Code -> effects += effect.id
            is Effect.If -> {
                collect(effect.cond, conditions)
                (effect.then + effect.otherwise).forEach { collect(it, conditions, effects) }
            }
            else -> Unit
        }
    }

    private fun condition(condition: Condition, file: String, path: String, place: Place) {
        when (condition) {
            is Condition.Stat -> {
                check(condition.name in Stats.stats, file, "$path.name") { "unknown stat \"${condition.name}\"" }
                bounds(condition.min, condition.max, file, path)
            }
            is Condition.Var -> {
                check(condition.name in variables, file, "$path.name") { "unknown variable \"${condition.name}\"" }
                bounds(condition.min, condition.max, file, path)
            }
            is Condition.Flag -> check(condition.name in Stats.flags, file, "$path.name") { "unknown flag \"${condition.name}\"" }
            is Condition.Hour -> check(condition.from in 0..24 && condition.to in 0..24, file, path) { "hours go from 0 to 24" }
            is Condition.StageIs -> Unit
            is Condition.Score -> {
                check(place == Place.REWARD, file, path) { "\"score\" is only known in game rewards" }
                bounds(condition.min, condition.max, file, path)
            }
            is Condition.All -> conditions(condition.of, file, path, place)
            is Condition.AnyOf -> conditions(condition.of, file, path, place)
            is Condition.Not -> condition(condition.of, file, "$path.of", place)
            is Condition.Chance -> {
                check(place != Place.DISPLAY, file, path) { "\"chance\" may only be used where the simulation evaluates it" }
                check(condition.percent in 0..100, file, "$path.percent") { "must be between 0 and 100" }
            }
            is Condition.Custom -> check(catalog.conditions.any { it.id == condition.id }, file, "$path.id") {
                "\"${condition.id}\" is not in the catalog"
            }
        }
    }

    private fun conditions(all: List<Condition>, file: String, path: String, place: Place) {
        check(all.isNotEmpty(), file, "$path.of") { "needs at least one condition" }
        all.forEachIndexed { index, inner -> condition(inner, file, "$path.of[$index]", place) }
    }

    private fun bounds(min: Int?, max: Int?, file: String, path: String) {
        check(min != null || max != null, file, path) { "needs \"min\" or \"max\"" }
        check(min == null || max == null || min <= max, file, path) { "\"min\" is above \"max\"" }
    }

    private fun effects(all: List<Effect>, file: String, path: String, place: Place): Unit = all.forEachIndexed { index, effect ->
        val here = "$path[$index]"
        when (effect) {
            is Effect.Add -> writable(effect.name, file, "$here.name")
            is Effect.Set -> writable(effect.name, file, "$here.name")
            is Effect.If -> {
                condition(effect.cond, file, "$here.cond", place)
                effects(effect.then, file, "$here.then", place)
                effects(effect.otherwise, file, "$here.else", place)
            }
            is Effect.Emit -> Unit
            is Effect.Code -> check(catalog.effects.any { it.id == effect.id }, file, "$here.id") { "\"${effect.id}\" is not in the catalog" }
        }
    }

    private fun writable(name: String, file: String, path: String) {
        val known = name in Stats.stats || name in variables || Stats.flags[name]?.set != null
        check(known, file, path) { "unknown or read-only name \"$name\"" }
    }

    private fun sprites(sheet: List<Sprite>, screen: ScreenDef, file: String, path: String): Unit = sheet.forEach { sprite ->
        check(sprite.width <= screen.width && sprite.height <= screen.height, file, path) { "is larger than \"${screen.id}\"" }
        check(sprite.colors.all { it < screen.colors }, file, path) { "uses a colour \"${screen.id}\" does not have" }
    }

    private fun sceneId(id: String, file: String, path: String): Unit = check(id in content.scenes, file, path) { "unknown scene \"$id\"" }

    private fun icon(name: String, file: String, path: String): Unit = check(name in content.icons, file, path) { "unknown icon \"$name\"" }

    private fun english(key: String, file: String, path: String) =
        check(content.strings[Content.ENGLISH]?.containsKey(key) == true, file, path) { "no English text for \"$key\"" }

    private fun color(value: String, file: String, path: String) =
        check(COLOR.matches(value), file, path) { "\"$value\" is not a colour like #1c3418" }

    private inline fun check(ok: Boolean, file: String, path: String, reason: () -> String) {
        if (!ok) error(file, path, reason())
    }

    private fun error(file: String, path: String, reason: String) {
        val problem = ContentProblem(file, path, reason)
        if (problem !in errors) errors += problem
    }

    private fun warn(file: String, path: String, reason: String) {
        warnings += ContentProblem(file, path, reason)
    }

    companion object {
        const val ICON_SLOT = 12
        const val MOST_ASLEEP = 240
        val OPENABLE = setOf(CareGroup.GAMES)
        private val NAME = Regex("[A-Z]{3}")
        private val COLOR = Regex("#[0-9a-fA-F]{6}")
    }
}
