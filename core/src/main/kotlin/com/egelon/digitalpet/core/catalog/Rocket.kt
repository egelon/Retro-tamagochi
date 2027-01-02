package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.model.GameResult
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.Rng
import com.egelon.digitalpet.core.pixel.PixelFrame
import kotlin.math.sign
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive

data class RocketRules(
    val asteroids: Int,
    val tries: Int,
    val slowest: Int,
    val fastest: Int,
    val pairPercent: Int,
    val escapeTicks: Int,
    val shortestWait: Int,
    val longestWait: Int,
)

data class RocketSky(val width: Int, val asteroidWidth: Int, val rocketWidth: Int) {
    val rocketLeft: Int get() = width - rocketWidth
    val visibleAfter: Int get() = 1
    val touchesAfter: Int get() = rocketLeft + 1
    val goneAfter: Int get() = width + asteroidWidth
}

data class Asteroid(val row: Int, val speed: Int, val startTick: Int) {
    fun flownAt(tick: Int): Int = maxOf(0, tick - startTick) * speed / MiniGame.TICKS_PER_SECOND

    fun tickOf(flown: Int): Int = startTick + (flown * MiniGame.TICKS_PER_SECOND + speed - 1) / speed
}

data class RocketState(
    val canvas: GameCanvas,
    val rules: RocketRules,
    val sky: RocketSky,
    val asteroids: List<Asteroid> = emptyList(),
    val row: Int = Rocket.ROWS / 2,
    val clock: Int = 0,
    val hits: Set<Int> = emptySet(),
    val crashedAt: Int? = null,
    val ticks: Int = 0,
) {
    val triesLeft: Int get() = maxOf(0, rules.tries - hits.size)
    val isOver: Boolean get() = triesLeft == 0 || asteroids.indices.all { it in hits || isGone(it) }
    val flying: List<Asteroid> get() = asteroids.filterIndexed { index, _ -> isFlying(index) }
    val touching: List<Int>
        get() = asteroids.indices.filter {
            isFlying(it) && asteroids[it].row == row && asteroids[it].flownAt(clock) >= sky.touchesAfter
        }

    fun isGone(index: Int): Boolean = asteroids[index].flownAt(clock) >= sky.goneAfter

    private fun isFlying(index: Int): Boolean =
        index !in hits && !isGone(index) && asteroids[index].flownAt(clock) >= sky.visibleAfter
}

object Rocket : MiniGame<RocketState> {
    override val id = "classic:rocket"
    override val cues = setOf(CRASH)
    const val CRASH = "crash"
    const val ROWS = 3
    private const val ROCKET = "rocket.sprite"
    private const val ASTEROID = "asteroid.sprite"
    private const val BURST = "crash.sprite"
    private const val START_TICKS = 30
    private const val PAIR_ATTEMPTS = 12
    private const val PERCENT = 100
    private const val FLAME_TICKS = 4
    private const val CRASH_TICKS = 18
    private const val END_TICKS = 84
    private const val TRIES_LEFT = 23
    private const val TRY_WIDTH = 2
    private const val FIRST_ROW_TOP = 2
    private const val ROW_HEIGHT = 5

    override fun start(pet: PetState, params: JsonObject, rng: Rng, setup: GameSetup): RocketState {
        fun number(name: String) = params.getValue(name).jsonPrimitive.int
        val rules = RocketRules(
            asteroids = number("asteroids"),
            tries = number("tries"),
            slowest = number("slowest"),
            fastest = number("fastest"),
            pairPercent = number("pairPercent"),
            escapeTicks = number("escapeTicks"),
            shortestWait = number("shortestWait"),
            longestWait = number("longestWait"),
        )
        val canvas = GameCanvas.of(pet.species, setup)
        val sky = RocketSky(canvas.width, canvas.spriteSize(ASTEROID).first, canvas.spriteSize(ROCKET).first)
        return RocketState(canvas, rules, sky, asteroidsOf(rules, sky, rng))
    }

    private fun asteroidsOf(rules: RocketRules, sky: RocketSky, rng: Rng): List<Asteroid> {
        val asteroids = mutableListOf<Asteroid>()
        var start = START_TICKS
        while (asteroids.size < rules.asteroids) {
            val first = asteroid(rules, rng, start)
            val isPair = rng.nextInt(PERCENT) < rules.pairPercent && asteroids.size + 1 < rules.asteroids
            val second = if (isPair) partnerOf(first, rules, sky, rng) else null
            val group = listOfNotNull(first, second)
            asteroids += group
            start = group.maxOf { it.tickOf(sky.goneAfter) } + rng.between(rules.shortestWait, rules.longestWait)
        }
        return asteroids
    }

    private fun asteroid(rules: RocketRules, rng: Rng, start: Int) =
        Asteroid(rng.nextInt(ROWS), rng.between(rules.slowest, rules.fastest), start)

    private fun partnerOf(first: Asteroid, rules: RocketRules, sky: RocketSky, rng: Rng): Asteroid? {
        val flight = first.tickOf(sky.goneAfter) - first.startTick
        return generateSequence { asteroid(rules, rng, first.startTick + rng.nextInt(flight)) }
            .take(PAIR_ATTEMPTS)
            .firstOrNull { canBeDodged(first, it, rules, sky) }
    }

    private fun canBeDodged(a: Asteroid, b: Asteroid, rules: RocketRules, sky: RocketSky): Boolean {
        if (a.row == b.row) return true
        val touches = listOf(a, b).map { it.tickOf(sky.touchesAfter) }
        val bothSeen = maxOf(a.tickOf(sky.visibleAfter), b.tickOf(sky.visibleAfter))
        val apart = maxOf(touches[1] - a.tickOf(sky.goneAfter), touches[0] - b.tickOf(sky.goneAfter))
        return touches.min() - bothSeen >= 2 * rules.escapeTicks || apart >= rules.escapeTicks
    }

    private fun Rng.between(least: Int, most: Int): Int = least + nextInt(most - least + 1)

    override fun onInput(g: RocketState, input: GameInput): RocketState {
        if (g.isOver) return g
        val step = when (input) {
            is GameInput.Tap -> if (input.y < g.canvas.height / 2) -1 else 1
            is GameInput.Rotate -> input.steps.sign
            GameInput.Back -> 0
        }
        return g.copy(row = (g.row + step).coerceIn(0, ROWS - 1))
    }

    override fun onTick(g: RocketState): RocketState {
        if (g.isOver) return g.copy(ticks = g.ticks + 1)
        val next = g.copy(clock = g.clock + 1)
        val touching = next.touching
        return if (touching.isEmpty()) next else next.copy(hits = next.hits + touching, crashedAt = next.clock)
    }

    override fun frame(g: RocketState): PixelFrame = g.canvas.run {
        draw {
            if (g.isOver && g.ticks >= CRASH_TICKS) {
                pet(if (g.triesLeft > 0) "happy" else "sad", g.ticks, width / 2)
            } else {
                g.asteroids.forEachIndexed { index, asteroid ->
                    if (asteroid in g.flying) sprite(ASTEROID, index % 2, asteroid.flownAt(g.clock) - g.sky.asteroidWidth, topOf(asteroid.row))
                }
                val isCrashing = g.crashedAt != null && g.clock + g.ticks - g.crashedAt < CRASH_TICKS
                if (isCrashing) sprite(BURST, 0, g.sky.rocketLeft, topOf(g.row))
                else sprite(ROCKET, g.clock / FLAME_TICKS % 2, g.sky.rocketLeft, topOf(g.row))
            }
            progress(g)
        }
    }

    private fun topOf(row: Int): Int = FIRST_ROW_TOP + row * ROW_HEIGHT

    private fun GamePicture.progress(g: RocketState) {
        g.asteroids.indices.forEach { index ->
            this[index, 0] = when {
                index in g.hits -> 2
                g.isGone(index) -> 3
                else -> 1
            }
        }
        repeat(g.triesLeft) { index ->
            repeat(TRY_WIDTH) { x -> this[TRIES_LEFT + index * (TRY_WIDTH + 1) + x, 0] = 3 }
        }
    }

    override fun result(g: RocketState): GameResult? =
        if (g.isOver && g.ticks >= END_TICKS) GameResult(g.triesLeft) else null

    override fun cue(g: RocketState): String? = CRASH.takeIf { g.crashedAt == g.clock && g.ticks == 0 }
}
