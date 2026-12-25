package com.egelon.digitalpet.core.engine

import com.egelon.digitalpet.core.model.LoggedAction
import com.egelon.digitalpet.core.model.MINUTE_MS
import com.egelon.digitalpet.core.model.Now
import com.egelon.digitalpet.core.model.PetEvent
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.PlayerRecord
import com.egelon.digitalpet.core.model.SaveFile
import com.egelon.digitalpet.core.model.SyncLog
import com.egelon.digitalpet.core.model.floorToMinute

data class Replayed(val pet: PetState, val record: PlayerRecord, val events: List<PetEvent> = emptyList())

data class Merged(val save: SaveFile, val events: List<PetEvent>)

class Merge(private val simulation: PetSimulation) {
    fun merge(first: SyncLog, second: SyncLog): SyncLog {
        val newest = if (second.basePet.lastProcessedEpochMs > first.basePet.lastProcessedEpochMs) second else first
        val from = newest.basePet.lastProcessedEpochMs
        val actions = (first.actions + second.actions)
            .distinctBy { it.action.uuid }
            .filter { it.now.minuteEpochMs >= from }
            .sortedWith(ORDER)
        return newest.copy(actions = actions)
    }

    fun replay(log: SyncLog, now: Now): Replayed {
        val replayed = replayActions(log)
        val step = simulation.advanceTo(replayed.pet, now)
        return Replayed(step.state, replayed.record.after(step), step.events)
    }

    fun absorb(log: SyncLog, seenByBoth: Set<String>, seenUntilEpochMs: Long): SyncLog {
        val ordered = log.actions.sortedWith(ORDER)
        val firstUnseen = ordered.firstOrNull { it.action.uuid !in seenByBoth }?.now?.epochMs ?: Long.MAX_VALUE
        val cut = floorToMinute(minOf(seenUntilEpochMs - CLOCK_MARGIN_MS, firstUnseen))
        val (absorbed, kept) = ordered.partition { it.now.epochMs < cut }
        if (absorbed.isEmpty()) return log.copy(actions = ordered)
        val base = replay(log.copy(actions = absorbed), Now(cut, absorbed.last().now.utcOffsetMinutes))
        return SyncLog(base.pet, base.record, kept)
    }

    fun apply(save: SaveFile, remote: SyncLog, remoteSentAtEpochMs: Long, now: Now): Merged {
        val local = requireNotNull(save.sync)
        val merged = merge(local, remote)
        val seen = local.actions.uuids() intersect remote.actions.uuids()
        val replayed = replay(merged, now)
        return Merged(
            save = SaveFile(replayed.pet, replayed.record, absorb(merged, seen, minOf(remoteSentAtEpochMs, now.epochMs))),
            events = replayed.events.filter { it.atEpochMs > save.pet.lastProcessedEpochMs },
        )
    }

    private fun replayActions(log: SyncLog): Replayed =
        log.actions.sortedWith(ORDER).fold(Replayed(log.basePet, log.baseRecord)) { current, logged ->
            val step = simulation.apply(current.pet, logged.action, logged.now)
            Replayed(step.state, current.record.after(step))
        }

    private fun List<LoggedAction>.uuids(): Set<String> = map { it.action.uuid }.toSet()

    companion object {
        const val CLOCK_MARGIN_MS = 2 * MINUTE_MS
        val ORDER: Comparator<LoggedAction> = compareBy({ it.now.epochMs }, { it.action.uuid })
    }
}
