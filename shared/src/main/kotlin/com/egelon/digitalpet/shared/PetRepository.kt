package com.egelon.digitalpet.shared

import androidx.datastore.core.DataStore
import com.egelon.digitalpet.core.content.NeedDef
import com.egelon.digitalpet.core.engine.Pairing
import com.egelon.digitalpet.core.engine.PairingRules
import com.egelon.digitalpet.core.engine.SyncDecision
import com.egelon.digitalpet.core.engine.SyncPacket
import com.egelon.digitalpet.core.engine.after
import com.egelon.digitalpet.core.model.Action
import com.egelon.digitalpet.core.model.LoggedAction
import com.egelon.digitalpet.core.model.Now
import com.egelon.digitalpet.core.model.PetEvent
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.PlayerRecord
import com.egelon.digitalpet.core.model.SaveFile
import com.egelon.digitalpet.core.model.Step
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PetSnapshot(
    val stored: StoredSave,
    val save: SaveFile?,
    val now: Now,
    val needs: List<Pair<String, NeedDef>>,
) {
    val pet: PetState? get() = save?.pet
}

enum class Origin { APP, BACKGROUND }

class Outcome(val action: Action?, val step: Step, val now: Now, val origin: Origin)

class PetRepository internal constructor(
    private val store: DataStore<StoredSave>,
    private val content: suspend () -> GameContent,
    private val clock: () -> PetClock,
    private val allowDebug: Boolean,
    private val appVersion: Int,
    private val afterChange: suspend (PetSnapshot, Outcome?) -> Unit,
) {
    private val current = MutableStateFlow<PetSnapshot?>(null)
    val snapshot: StateFlow<PetSnapshot?> = current.asStateFlow()

    suspend fun refresh(origin: Origin = Origin.APP): PetSnapshot = change { before ->
        val save = before.save ?: return@change Change(before.stored)
        val step = content().simulation.advanceTo(save.pet, before.now)
        val events = before.lostContent + step.events
        Change(before.stored, save.after(step), Outcome(null, step.copy(events = events), before.now, origin))
    }.first

    suspend fun submit(action: Action, origin: Origin = Origin.APP): Step? {
        if (action is Action.Debug && !allowDebug) return null
        return change { before -> perform(before, action, origin) }.second?.step
    }

    suspend fun packet(): SyncPacket {
        val snapshot = current.value ?: refresh(Origin.BACKGROUND)
        return packet(snapshot.stored, snapshot.save, clock().now())
    }

    suspend fun receive(remote: SyncPacket): SyncDecision {
        var decision: SyncDecision = SyncDecision.Wait
        change { before ->
            decision = PairingRules.decide(packet(before.stored, before.save, before.now), remote, before.now)
            follow(decision, before, remote)
        }
        return decision
    }

    suspend fun keep(deviceId: String) {
        change { before -> Change(before.stored.copy(keep = deviceId), before.save) }
    }

    suspend fun markWarped() {
        change { before -> Change(before.stored.copy(warped = true), before.save) }
    }

    suspend fun exportSave(): String? = current.value?.save?.let { content().codec.encode(it) }

    suspend fun importSave(text: String) {
        if (!allowDebug) return
        val save = content().codec.decode(text).save
        change { before -> Change(before.stored.copy(warped = true, pairing = null), save.copy(sync = null)) }
    }

    private suspend fun perform(before: Before, action: Action, origin: Origin): Change {
        val now = before.now.copy(epochMs = maxOf(before.now.epochMs, before.stored.lastActionEpochMs + 1))
        val save = before.save
        if (save == null && action !is Action.NewEgg) return Change(before.stored)
        val simulation = content().simulation
        val step = save?.let { simulation.apply(it.pet, action, now) } ?: simulation.start(action as Action.NewEgg, now)
        val log = save?.sync?.takeUnless { PairingRules.isTooLongApart(it, now) }
            ?.let { it.copy(actions = it.actions + LoggedAction(action, now, before.stored.deviceId)) }
        val stored = before.stored.copy(
            lastActionEpochMs = now.epochMs,
            warped = before.stored.warped || action is Action.Debug || !clock().isSystem,
        )
        val record = (save?.record ?: PlayerRecord()).after(step)
        return Change(stored, SaveFile(step.state, record, log), Outcome(action, step, now, origin))
    }

    private suspend fun follow(decision: SyncDecision, before: Before, remote: SyncPacket): Change {
        val stored = before.stored
        val save = before.save
        return when (decision) {
            SyncDecision.Lead -> {
                val samePair = stored.pairing != null && !stored.warped && stored.pairing.pairId == remote.pairing?.pairId
                val led = PairingRules.lead(requireNotNull(save), remote, samePair, before.now)
                Change(stored.copy(pairing = newPairing(remote, before.now), keep = null), led)
            }
            SyncDecision.Adopt -> {
                clock().reset()
                val pairing = requireNotNull(remote.pairing)
                val adopted = stored.copy(
                    pairing = pairing.copy(partnerId = remote.deviceId),
                    lastActionEpochMs = remote.lastActionEpochMs,
                    warped = false,
                    keep = null,
                )
                Change(adopted, remote.save)
            }
            SyncDecision.MergeLogs -> {
                val merged = content().merge
                    .apply(requireNotNull(save), requireNotNull(remote.save?.sync), remote.sentAtEpochMs, before.now)
                val step = Step(merged.save.pet, merged.events, save.pet)
                Change(
                    stored.copy(lastActionEpochMs = maxOf(stored.lastActionEpochMs, remote.lastActionEpochMs)),
                    merged.save,
                    Outcome(null, step, before.now, Origin.BACKGROUND),
                )
            }
            else -> Change(stored, save)
        }
    }

    private fun newPairing(remote: SyncPacket, now: Now) =
        Pairing(UUID.randomUUID().toString(), remote.deviceId, now.epochMs)

    private suspend fun packet(stored: StoredSave, save: SaveFile?, now: Now) = SyncPacket(
        deviceId = stored.deviceId,
        appVersion = appVersion,
        contentHash = content().content.hash,
        sentAtEpochMs = now.epochMs,
        pairing = stored.pairing,
        save = save,
        lastActionEpochMs = stored.lastActionEpochMs,
        warped = stored.warped || !clock().isSystem,
        keep = stored.keep,
    )

    private suspend fun change(edit: suspend (Before) -> Change): Pair<PetSnapshot, Outcome?> {
        val game = content()
        var result: Change? = null
        var now = clock().now()
        val stored = store.updateData { stored ->
            val loaded = stored.save?.let(game.codec::decode)
            now = clock().now().let { it.copy(epochMs = maxOf(it.epochMs, loaded?.save?.pet?.lastProcessedEpochMs ?: 0)) }
            val change = edit(Before(stored, loaded?.save, loaded?.events.orEmpty(), now))
            result = change
            change.stored.copy(save = change.save?.let(game.codec::encodeToTree))
        }
        val change = requireNotNull(result)
        val needs = change.save?.pet?.let { game.simulation.activeNeeds(it, now) }.orEmpty()
        val snapshot = PetSnapshot(stored, change.save, clock().now(), needs)
        current.value = snapshot
        afterChange(snapshot, change.outcome)
        return snapshot to change.outcome
    }

    private fun SaveFile.after(step: Step) = copy(pet = step.state, record = record.after(step))

    private class Before(
        val stored: StoredSave,
        val save: SaveFile?,
        val lostContent: List<PetEvent>,
        val now: Now,
    )

    private class Change(val stored: StoredSave, val save: SaveFile? = null, val outcome: Outcome? = null)
}
