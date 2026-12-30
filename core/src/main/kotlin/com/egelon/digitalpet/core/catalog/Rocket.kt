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

data class RocketSky(val height: Int, val asteroidSize: Int, val rocketSize: Int) {
    val rocketTop: Int get() = height - rocketSize
    val visibleAfter: Int get() = 1
    val touchesAfter: Int get() = rocketTop - TOP + 1
    val goneAfter: Int get() = height - TOP + asteroidSize

    companion object {
        const val TOP = 5
    }
}

data class Asteroid(val column: Int, val speed: Int, val startTick: Int) {
    fun fallenAt(tick: Int): Int = maxOf(0, tick - startTick) * speed / MiniGame.TICKS_PER_SECOND

    fun tickOf(fallen: Int): Int = startTick + (fallen * MiniGame.TICKS_PER_SECOND + speed - 1) / speed
}

data class RocketState(
    val canvas: GameCanvas,
    val rules: RocketRules,
    val sky: RocketSky,
    val asteroids: List<Asteroid> = emptyList(),
    val column: Int = Rocket.COLUMNS / 2,
    val clock: Int = 0,
    val hits: Set<Int> = emptySet(),
    val crashedAt: Int? = null,
    val ticks: Int = 0,
) {
    val triesLeft: Int get() = maxOf(0, rules.tries - hits.size)
    val isOver: Boolean get() = triesLeft == 0 || asteroids.indices.all { it in hits || isGone(it) }
    val falling: List<Asteroid> get() = asteroids.filterIndexed { index, _ -> isFalling(index) }
    val touching: List<Int>
        get() = asteroids.indices.filter {
            isFalling(it) && asteroids[it].column == column && asteroids[it].fallenAt(clock) >= sky.touchesAfter
        }

    fun isGone(index: Int): Boolean = asteroids[index].fallenAt(clock) >= sky.goneAfter

    private fun isFalling(index: Int): Boolean =
        index !in hits && !isGone(index) && asteroids[index].fallenAt(clock) >= sky.visibleAfter
}

object Rocket : MiniGame<RocketState> {
    override val id = "classic:rocket"
    override val cues = setOf(CRASH)
    const val CRASH = "crash"
    const val COLUMNS = 3
    private const val ROCKET = "rocket.sprite"
    private const val ASTEROID = "asteroid.sprite"
    private const val BURST = "crash.sprite"
    private const val START_TICKS = 30
    private const val PAIR_ATTEMPTS = 12
    private const val PERCENT = 100
    private const val FLAME_TICKS = 4
    private const val CRASH_TICKS = 18
    private const val END_TICKS = 84
    private const val TRIES_ROW = 2
    private const val TRY_SIZE = 2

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
        val sky = RocketSky(canvas.height, canvas.spriteSize(ASTEROID).second, canvas.spriteSize(ROCKET).second)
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
        Asteroid(rng.nextInt(COLUMNS), rng.between(rules.slowest, rules.fastest), start)

    private fun partnerOf(first: Asteroid, rules: RocketRules, sky: RocketSky, rng: Rng): Asteroid? {
        val fall = first.tickOf(sky.goneAfter) - first.startTick
        return generateSequence { asteroid(rules, rng, first.startTick + rng.nextInt(fall)) }
            .take(PAIR_ATTEMPTS)
            .firstOrNull { canBeDodged(first, it, rules, sky) }
    }

    private fun canBeDodged(a: Asteroid, b: Asteroid, rules: RocketRules, sky: RocketSky): Boolean {
        if (a.column == b.column) return true
        val touches = listOf(a, b).map { it.tickOf(sky.touchesAfter) }
        val bothSeen = maxOf(a.tickOf(sky.visibleAfter), b.tickOf(sky.visibleAfter))
        val apart = maxOf(touches[1] - a.tickOf(sky.goneAfter), touches[0] - b.tickOf(sky.goneAfter))
        return touches.min() - bothSeen >= 2 * rules.escapeTicks || apart >= rules.escapeTicks
    }

    private fun Rng.between(least: Int, most: Int): Int = least + nextInt(most - least + 1)

    override fun onInput(g: RocketState, input: GameInput): RocketState {
        if (g.isOver) return g
        val step = when (input) {
            is GameInput.Tap -> if (input.x < g.canvas.width / 2) -1 else 1
            is GameInput.Rotate -> input.steps.sign
            GameInput.Back -> 0
        }
        return g.copy(column = (g.column + step).coerceIn(0, COLUMNS - 1))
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
                    if (asteroid in g.falling) {
                        val top = RocketSky.TOP - g.sky.asteroidSize + asteroid.fallenAt(g.clock)
                        sprite(ASTEROID, index % 2, leftOf(asteroid.column, spriteSize(ASTEROID).first), top)
                    }
                }
                val isCrashing = g.crashedAt != null && g.clock + g.ticks - g.crashedAt < CRASH_TICKS
                sprite(ROCKET, g.clock / FLAME_TICKS % 2, leftOf(g.column, spriteSize(ROCKET).first), g.sky.rocketTop)
                if (isCrashing) sprite(BURST, 0, leftOf(g.column, spriteSize(BURST).first), g.sky.rocketTop)
                for (y in 0 until RocketSky.TOP) for (x in 0 until width) this[x, y] = 0
            }
            progress(g, (width - g.rules.asteroids) / 2)
        }
    }

    private fun GameCanvas.leftOf(column: Int, spriteWidth: Int): Int =
        (2 * column + 1) * width / (2 * COLUMNS) - spriteWidth / 2

    private fun PixelFrame.progress(g: RocketState, left: Int) {
        g.asteroids.indices.forEach { index ->
            this[left + index, 0] = when {
                index in g.hits -> 2
                g.isGone(index) -> 3
                else -> 1
            }
        }
        repeat(g.triesLeft) { index ->
            for (y in 0 until TRY_SIZE) for (x in 0 until TRY_SIZE) this[left + index * (TRY_SIZE + 1) + x, TRIES_ROW + y] = 3
        }
    }

    override fun result(g: RocketState): GameResult? =
        if (g.isOver && g.ticks >= END_TICKS) GameResult(g.triesLeft) else null

    override fun cue(g: RocketState): String? = CRASH.takeIf { g.crashedAt == g.clock && g.ticks == 0 }
}
