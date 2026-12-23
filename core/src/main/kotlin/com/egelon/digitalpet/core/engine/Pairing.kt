package com.egelon.digitalpet.core.engine

import com.egelon.digitalpet.core.model.DAY_MS
import com.egelon.digitalpet.core.model.Now
import com.egelon.digitalpet.core.model.SaveFile
import com.egelon.digitalpet.core.model.SyncLog
import kotlinx.serialization.Serializable

@Serializable
data class Pairing(val pairId: String, val partnerId: String, val pairedAtEpochMs: Long)

@Serializable
data class SyncPacket(
    val deviceId: String,
    val appVersion: Int,
    val contentHash: String,
    val sentAtEpochMs: Long,
    val pairing: Pairing? = null,
    val save: SaveFile? = null,
    val lastActionEpochMs: Long = 0,
    val warped: Boolean = false,
    val keep: String? = null,
)

sealed interface SyncDecision {
    data object Wait : SyncDecision
    data class NeedsUpdate(val localIsOlder: Boolean) : SyncDecision
    data object AskWhichPet : SyncDecision
    data object Lead : SyncDecision
    data object Adopt : SyncDecision
    data object MergeLogs : SyncDecision
}

object PairingRules {
    const val MAX_APART_MS = 30 * DAY_MS

    fun decide(local: SyncPacket, remote: SyncPacket, now: Now): SyncDecision {
        if (local.appVersion != remote.appVersion || local.contentHash != remote.contentHash) {
            return SyncDecision.NeedsUpdate(isOlder(local, remote))
        }
        val here = local.trusted()
        val there = remote.trusted()
        val samePair = here.pairing != null && here.pairing.pairId == there.pairing?.pairId
        return when {
            samePair && canMerge(here, now) && canMerge(there, now) -> SyncDecision.MergeLogs
            samePair -> if (isMoreRecent(here, there)) SyncDecision.Lead else SyncDecision.Wait
            isInvited(here, there) -> SyncDecision.Adopt
            isInvited(there, here) -> SyncDecision.Wait
            here.save == null -> SyncDecision.Wait
            there.save == null -> SyncDecision.Lead
            here.deviceId in setOf(here.keep, there.keep) -> SyncDecision.Lead
            there.deviceId in setOf(here.keep, there.keep) -> SyncDecision.Wait
            else -> SyncDecision.AskWhichPet
        }
    }

    fun lead(save: SaveFile, remote: SyncPacket, samePair: Boolean, now: Now): SaveFile {
        val other = remote.trusted().save?.record
        val record = if (samePair || other == null) save.record else save.record.including(other.releaseLiving(now.epochMs))
        return SaveFile(save.pet, record, SyncLog(save.pet, record))
    }

    fun isTooLongApart(log: SyncLog, now: Now): Boolean =
        now.epochMs - log.basePet.lastProcessedEpochMs > MAX_APART_MS

    private fun canMerge(packet: SyncPacket, now: Now): Boolean =
        packet.save?.sync?.let { !isTooLongApart(it, now) } ?: false

    private fun isInvited(guest: SyncPacket, host: SyncPacket): Boolean =
        host.save?.sync != null &&
            host.pairing?.partnerId == guest.deviceId &&
            host.pairing.pairedAtEpochMs > (guest.pairing?.pairedAtEpochMs ?: Long.MIN_VALUE)

    private fun isMoreRecent(here: SyncPacket, there: SyncPacket): Boolean =
        compareValuesBy(here, there, SyncPacket::lastActionEpochMs, SyncPacket::deviceId) > 0

    private fun isOlder(here: SyncPacket, there: SyncPacket): Boolean =
        compareValuesBy(here, there, SyncPacket::appVersion, SyncPacket::contentHash) < 0

    private fun SyncPacket.trusted(): SyncPacket = if (warped) copy(pairing = null, save = null, keep = null) else this
}
