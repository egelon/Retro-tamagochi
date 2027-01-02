package com.egelon.digitalpet.core.engine

import com.egelon.digitalpet.core.model.Ending
import com.egelon.digitalpet.core.model.EventName
import com.egelon.digitalpet.core.model.Life
import com.egelon.digitalpet.core.model.PetEvent
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.PlayerRecord
import com.egelon.digitalpet.core.model.StageEntry
import com.egelon.digitalpet.core.model.Step

fun PlayerRecord.after(step: Step): PlayerRecord {
    val aged = withAge(step.before)
    val ended = step.events.filter { it.lifeId == step.before.lifeId }.fold(aged, PlayerRecord::after)
    val state = step.state
    if (ended.lives.any { it.lifeId == state.lifeId }) return ended.withAge(state)
    val started = ended.releaseLiving(state.lastProcessedEpochMs).startLife(state)
    return step.events.filter { it.lifeId == state.lifeId && it.lifeId != step.before.lifeId }
        .fold(started, PlayerRecord::after)
        .withAge(state)
}

fun PlayerRecord.releaseLiving(atEpochMs: Long): PlayerRecord = copy(
    lives = lives.map { if (it.ending == null) it.copy(ending = Ending.RELEASED, endedEpochMs = atEpochMs) else it },
)

fun PlayerRecord.including(other: PlayerRecord): PlayerRecord {
    val known = lives.map { it.lifeId }.toSet()
    val added = other.lives.filter { it.lifeId !in known }
    return copy(
        petsRaised = petsRaised + added.count { it.stages.size > 1 },
        bestAgeDays = maxOf(bestAgeDays, other.bestAgeDays),
        lives = (lives + added).sortedWith(compareBy(Life::bornEpochMs, Life::lifeId)),
    )
}

private fun PlayerRecord.startLife(state: PetState): PlayerRecord {
    val parent = lives.firstOrNull { it.lifeId == state.parentLifeId }
    return copy(
        lives = lives + Life(
            lifeId = state.lifeId,
            parentLifeId = state.parentLifeId,
            name = state.name,
            generation = (parent?.generation ?: 0) + 1,
            rulesetId = state.rulesetId,
            stages = listOf(StageEntry(state.species, state.lastProcessedEpochMs)),
            bornEpochMs = state.lastProcessedEpochMs,
        ),
    )
}

private fun PlayerRecord.after(event: PetEvent): PlayerRecord = when (event.name) {
    EventName.Hatched -> copy(petsRaised = petsRaised + 1).withStage(event)
    EventName.Evolved -> withStage(event)
    EventName.Died -> update(event.lifeId) { it.copy(ending = Ending.DIED, endedEpochMs = event.atEpochMs) }
    else -> this
}

private fun PlayerRecord.withStage(event: PetEvent): PlayerRecord =
    update(event.lifeId) { it.copy(stages = it.stages + StageEntry(event.species, event.atEpochMs)) }

private fun PlayerRecord.withAge(state: PetState): PlayerRecord {
    val life = lives.firstOrNull { it.lifeId == state.lifeId } ?: return this
    if (life.ageDays == state.age && bestAgeDays >= state.age) return this
    return update(state.lifeId) { it.copy(ageDays = state.age) }.copy(bestAgeDays = maxOf(bestAgeDays, state.age))
}

private fun PlayerRecord.update(lifeId: String, change: (Life) -> Life): PlayerRecord =
    copy(lives = lives.map { if (it.lifeId == lifeId) change(it) else it })
