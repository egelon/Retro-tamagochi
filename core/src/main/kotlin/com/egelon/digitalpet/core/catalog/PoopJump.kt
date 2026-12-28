package com.egelon.digitalpet.core.catalog

import com.egelon.digitalpet.core.model.GameResult
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.Rng
import com.egelon.digitalpet.core.pixel.PixelFrame
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive

data class PoopJumpRules(
    val poops: Int,
    val poopsPerPoint: Int,
    val firstSpeed: Int,
    val lastSpeed: Int,
    val firstLeeway: Int,
    val lastLeeway: Int,
    val shortestWait: Int,
    val longestWait: Int,
) {
    fun speedAt(round: Int): Int = between(firstSpeed, lastSpeed, round)

    fun leewayAt(round: Int): Int = between(firstLeeway, lastLeeway, round)

    private fun between(first: Int, last: Int, round: Int): Int = first + (last - first) * round / maxOf(1, poops - 1)
}

data class PoopJumpState(
    val canvas: GameCanvas,
    val rules: PoopJumpRules,
    val track: List<Int> = emptyList(),
    val travelled: Int = 0,
    val outcomes: List<Boolean> = emptyList(),
    val jumpTicks: Int? = null,
    val jumpLength: Int = 0,
    val rest: Int = 0,
    val stumbled: Boolean = false,
    val ticks: Int = 0,
) {
    val isPast: Boolean get() = outcomes.size == rules.poops
    val isOver: Boolean get() = isPast && !stumbled && jumpTicks == null
    val isComing: Boolean get() = !isPast && poopLeft < canvas.width
    val petSize: Pair<Int, Int> get() = canvas.poseSize(PoopJump.JUMPING)
    val poopSize: Pair<Int, Int> get() = canvas.spriteSize(PoopJump.POOP)
    val round: Int get() = (if (stumbled) outcomes.size - 1 else outcomes.size).coerceAtMost(rules.poops - 1)
    val speed: Int get() = rules.speedAt(round)
    val leeway: Int get() = rules.leewayAt(round)
    val points: Int get() = outcomes.count { it } / rules.poopsPerPoint
    val hits: Int get() = outcomes.count { !it }
    val score: Int get() = maxOf(0, points - hits)
    val poopLeft: Int get() = leftOf(round)
    val touchWidth: Int get() = petSize.first + poopSize.first - 2 * (PoopJump.PET_MARGIN + PoopJump.POOP_MARGIN)
    val hasPassed: Boolean get() = poopLeft + poopSize.first - PoopJump.POOP_MARGIN <= PoopJump.PET_MARGIN
    val isTouching: Boolean
        get() = poopLeft + PoopJump.POOP_MARGIN < petSize.first - PoopJump.PET_MARGIN && !hasPassed
    val highest: Int get() = (canvas.height - petSize.second).coerceIn(poopSize.second, PoopJump.HIGHEST_JUMP)
    val lift: Int
        get() = jumpTicks?.let { minOf(it * PoopJump.LIFT_PER_TICK, (jumpLength - it) * PoopJump.LIFT_PER_TICK, highest) } ?: 0
    val poopsOnTrack: List<Int>
        get() = track.indices.filter { outcomes.getOrNull(it) != false || (stumbled && it == round) }.map(::leftOf)

    fun jumpLengthAt(round: Int): Int {
        val overlap = touchWidth * MiniGame.TICKS_PER_SECOND / rules.speedAt(round) + 1
        val climb = (poopSize.second + PoopJump.LIFT_PER_TICK - 1) / PoopJump.LIFT_PER_TICK
        return overlap + rules.leewayAt(round) + 2 * climb
    }

    private fun leftOf(poop: Int): Int = track[poop] - travelled / MiniGame.TICKS_PER_SECOND
}

object PoopJump : MiniGame<PoopJumpState> {
    override val id = "classic:poop-jump"
    override val cues = setOf(SPLAT)
    const val SPLAT = "splat"
    const val POOP = "poop.sprite"
    const val JUMPING = "happy"
    const val PET_MARGIN = 2
    const val POOP_MARGIN = 1
    const val LIFT_PER_TICK = 2
    const val HIGHEST_JUMP = 6
    private const val REST_TICKS = 3
    private const val START_TICKS = 30
    private const val STUMBLE_TICKS = 30
    private const val END_TICKS = 66
    private const val RUNNING_PACE = 2

    override fun start(pet: PetState, params: JsonObject, rng: Rng, setup: GameSetup): PoopJumpState {
        fun number(name: String) = params.getValue(name).jsonPrimitive.int
        val rules = PoopJumpRules(
            poops = number("poops"),
            poopsPerPoint = number("poopsPerPoint"),
            firstSpeed = number("firstSpeed"),
            lastSpeed = number("lastSpeed"),
            firstLeeway = number("firstLeeway"),
            lastLeeway = number("lastLeeway"),
            shortestWait = number("shortestWait"),
            longestWait = number("longestWait"),
        )
        val state = PoopJumpState(GameCanvas.of(pet.species, setup), rules)
        return state.copy(track = trackOf(state, rng))
    }

    private fun trackOf(g: PoopJumpState, rng: Rng): List<Int> {
        val start = g.canvas.width + g.rules.firstSpeed * START_TICKS / MiniGame.TICKS_PER_SECOND
        return (1 until g.rules.poops).runningFold(start) { left, round ->
            val range = g.rules.longestWait - g.rules.shortestWait
            val drawn = rng.nextInt(range + 1)
            val wait = g.rules.shortestWait + drawn * drawn / maxOf(1, range)
            val ticks = g.jumpLengthAt(round - 1) + REST_TICKS + wait
            left + ticks * g.rules.speedAt(round) / MiniGame.TICKS_PER_SECOND + 1
        }
    }

    override fun onInput(g: PoopJumpState, input: GameInput): PoopJumpState {
        if (input !is GameInput.Tap || g.isOver || g.stumbled || g.jumpTicks != null || g.rest > 0) return g
        return g.copy(jumpTicks = 0, jumpLength = g.jumpLengthAt(g.round))
    }

    override fun onTick(g: PoopJumpState): PoopJumpState {
        val next = g.copy(ticks = g.ticks + 1)
        val moved = when {
            g.isOver -> return next
            g.stumbled -> if (next.ticks < STUMBLE_TICKS) next else next.copy(stumbled = false)
            else -> move(land(next))
        }
        return if (moved.isOver) moved.copy(ticks = 0) else moved
    }

    private fun land(g: PoopJumpState): PoopJumpState {
        val jumped = g.jumpTicks?.plus(1) ?: return g.copy(rest = maxOf(0, g.rest - 1))
        return if (jumped < g.jumpLength) g.copy(jumpTicks = jumped) else g.copy(jumpTicks = null, rest = REST_TICKS)
    }

    private fun move(g: PoopJumpState): PoopJumpState {
        val next = g.copy(travelled = g.travelled + g.speed)
        return when {
            next.isPast -> next
            next.isTouching && next.lift < next.poopSize.second ->
                next.copy(outcomes = next.outcomes + false, stumbled = true, jumpTicks = null, ticks = 0)
            next.hasPassed -> next.copy(outcomes = next.outcomes + true)
            else -> next
        }
    }

    override fun frame(g: PoopJumpState): PixelFrame = g.canvas.run {
        draw {
            val center = g.petSize.first / 2
            if (g.isOver) {
                pet(if (g.score > 0) "happy" else "sad", g.ticks, width / 2)
            } else {
                when {
                    g.stumbled -> pet("sad", g.ticks, center)
                    g.jumpTicks != null -> pet(JUMPING, 0, center, mirrored = true, lift = g.lift)
                    else -> pet("walk", g.ticks * RUNNING_PACE, center, mirrored = true)
                }
                g.poopsOnTrack.forEach { sprite(POOP, 0, it, height - g.poopSize.second) }
            }
            dots(g.points, row = 0, shade = 3)
            dots(g.hits, row = 2, shade = 2)
        }
    }

    override fun result(g: PoopJumpState): GameResult? =
        if (g.isOver && g.ticks >= END_TICKS) GameResult(g.score) else null

    override fun cue(g: PoopJumpState): String? = SPLAT.takeIf { g.stumbled && g.ticks == 0 }
}
