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
)

data class PoopJumpState(
    val canvas: GameCanvas,
    val rules: PoopJumpRules,
    val seed: Long,
    val wait: Int,
    val outcomes: List<Boolean> = emptyList(),
    val poopTicks: Int = 0,
    val jumpTicks: Int? = null,
    val jumpLength: Int = 0,
    val rest: Int = 0,
    val stumbled: Boolean = false,
    val ticks: Int = 0,
) {
    val isOver: Boolean get() = outcomes.size == rules.poops && !stumbled
    val isComing: Boolean get() = !isOver && wait == 0
    val petSize: Pair<Int, Int> get() = canvas.poseSize(PoopJump.JUMPING)
    val poopSize: Pair<Int, Int> get() = canvas.spriteSize(PoopJump.POOP)
    val round: Int get() = if (stumbled) outcomes.size - 1 else outcomes.size
    val speed: Int get() = between(rules.firstSpeed, rules.lastSpeed)
    val leeway: Int get() = between(rules.firstLeeway, rules.lastLeeway)
    val points: Int get() = outcomes.count { it } / rules.poopsPerPoint
    val hits: Int get() = outcomes.count { !it }
    val score: Int get() = maxOf(0, points - hits)
    val poopLeft: Int get() = canvas.width - poopTicks * speed / MiniGame.TICKS_PER_SECOND
    val touchWidth: Int get() = petSize.first + poopSize.first - 2 * (PoopJump.PET_MARGIN + PoopJump.POOP_MARGIN)
    val isTouching: Boolean
        get() = poopLeft + PoopJump.POOP_MARGIN < petSize.first - PoopJump.PET_MARGIN &&
            poopLeft + poopSize.first - PoopJump.POOP_MARGIN > PoopJump.PET_MARGIN
    val highest: Int get() = (canvas.height - petSize.second).coerceIn(poopSize.second, PoopJump.HIGHEST_JUMP)
    val lift: Int
        get() = jumpTicks?.let { minOf(it * PoopJump.LIFT_PER_TICK, (jumpLength - it) * PoopJump.LIFT_PER_TICK, highest) } ?: 0

    private fun between(first: Int, last: Int): Int = first + (last - first) * round / maxOf(1, rules.poops - 1)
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
    private const val REST_TICKS = 6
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
        return PoopJumpState(GameCanvas.of(pet.species, setup), rules, rng.seed, wait = rules.longestWait)
    }

    override fun onInput(g: PoopJumpState, input: GameInput): PoopJumpState {
        if (input !is GameInput.Tap || g.isOver || g.stumbled || g.jumpTicks != null || g.rest > 0) return g
        val overlap = g.touchWidth * MiniGame.TICKS_PER_SECOND / g.speed + 1
        val climb = (g.poopSize.second + LIFT_PER_TICK - 1) / LIFT_PER_TICK
        return g.copy(jumpTicks = 0, jumpLength = overlap + g.leeway + 2 * climb)
    }

    override fun onTick(g: PoopJumpState): PoopJumpState {
        val next = g.copy(ticks = g.ticks + 1)
        return when {
            g.isOver -> next
            g.stumbled -> if (next.ticks < STUMBLE_TICKS) next else nextRound(next.copy(stumbled = false))
            else -> move(land(next))
        }
    }

    private fun land(g: PoopJumpState): PoopJumpState {
        val jumped = g.jumpTicks?.plus(1) ?: return g.copy(rest = maxOf(0, g.rest - 1))
        return if (jumped < g.jumpLength) g.copy(jumpTicks = jumped) else g.copy(jumpTicks = null, rest = REST_TICKS)
    }

    private fun move(g: PoopJumpState): PoopJumpState {
        if (!g.isComing) return g.copy(wait = g.wait - 1)
        val next = g.copy(poopTicks = g.poopTicks + 1)
        return when {
            next.isTouching && next.lift < next.poopSize.second ->
                next.copy(outcomes = next.outcomes + false, stumbled = true, jumpTicks = null, ticks = 0)
            next.poopLeft + next.poopSize.first <= 0 -> nextRound(next.copy(outcomes = next.outcomes + true))
            else -> next
        }
    }

    private fun nextRound(g: PoopJumpState): PoopJumpState {
        val rng = Rng(g.seed)
        val wait = g.rules.shortestWait + rng.nextInt(g.rules.longestWait - g.rules.shortestWait + 1)
        val next = g.copy(seed = rng.seed, wait = wait, poopTicks = 0)
        return if (next.isOver) next.copy(ticks = 0) else next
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
                if (g.isComing) sprite(POOP, 0, g.poopLeft, height - g.poopSize.second)
            }
            dots(g.points, row = 0, shade = 3)
            dots(g.hits, row = 2, shade = 2)
        }
    }

    override fun result(g: PoopJumpState): GameResult? =
        if (g.isOver && g.ticks >= END_TICKS) GameResult(g.score) else null

    override fun cue(g: PoopJumpState): String? = SPLAT.takeIf { g.stumbled && g.ticks == 0 }
}
