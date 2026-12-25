package com.egelon.digitalpet.shared.sync

import android.net.Uri
import android.os.SystemClock
import android.util.Log
import com.egelon.digitalpet.core.engine.SaveCodec
import com.egelon.digitalpet.core.engine.SyncDecision
import com.egelon.digitalpet.core.engine.SyncPacket
import com.egelon.digitalpet.shared.AppGraph
import com.egelon.digitalpet.shared.Origin
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.wearable.Asset
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableStatusCodes
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

sealed interface SyncNotice {
    data class UpdateNeeded(val here: Boolean) : SyncNotice
    data class WhichPet(val local: SyncPacket, val remote: SyncPacket) : SyncNotice
}

class PetSync(private val graph: AppGraph) {
    private val data = Wearable.getDataClient(graph.context)
    private val capabilities = Wearable.getCapabilityClient(graph.context)
    private val nodes = Wearable.getNodeClient(graph.context)
    private val pulling = Mutex()
    private val received = mutableMapOf<String, Long>()
    private val notices = MutableStateFlow<SyncNotice?>(null)
    val notice: StateFlow<SyncNotice?> = notices.asStateFlow()

    @Volatile
    private var published: Any? = null

    @Volatile
    private var watchSeen: Pair<Long, Boolean>? = null

    @Volatile
    private var announced: Boolean? = null

    suspend fun notifiesHere(): Boolean {
        if (graph.profile.isWatch) return true
        val now = SystemClock.elapsedRealtime()
        watchSeen?.takeIf { now - it.first < REACHABLE_FOR_MS }?.let { return !it.second }
        val reachable = withTimeoutOrNull(TIMEOUT_MS) {
            attempt { capabilities.getCapability(WATCH_CAPABILITY, CapabilityClient.FILTER_REACHABLE).await().nodes.isNotEmpty() }
        } ?: false
        watchSeen = now to reachable
        return !reachable
    }

    suspend fun connectionChanged() {
        watchSeen = null
        graph.repository.refresh(Origin.BACKGROUND)
    }

    suspend fun announce() {
        val canNotify = graph.notifier.isAllowed
        if (!graph.profile.isWatch || announced == canNotify) return
        val done = withTimeoutOrNull(TIMEOUT_MS) { attempt { announce(canNotify) } }
        if (done != null) announced = canNotify
    }

    private suspend fun announce(canNotify: Boolean) = try {
        if (canNotify) capabilities.addLocalCapability(WATCH_CAPABILITY).await() else capabilities.removeLocalCapability(WATCH_CAPABILITY).await()
        Unit
    } catch (error: ApiException) {
        if (error.statusCode !in ALREADY_ANNOUNCED) throw error
        Unit
    }

    suspend fun publish() {
        val packet = graph.repository.packet()
        val content = fingerprint(packet)
        if (content == published) return
        val request = PutDataMapRequest.create(PATH).apply {
            dataMap.putAsset(PACKET, Asset.createFromBytes(zip(packet)))
        }.asPutDataRequest().setUrgent()
        val sent = withTimeoutOrNull(TIMEOUT_MS) { attempt { data.putDataItem(request).await() } }
        if (sent != null) published = content
    }

    suspend fun pull() = pulling.withLock {
        val packets = withTimeoutOrNull(TIMEOUT_MS) { attempt { remotePackets() } } ?: return@withLock
        packets.filter { received[it.deviceId] != it.sentAtEpochMs }.forEach { receive(it) }
    }

    suspend fun keep(deviceId: String) {
        val asked = notices.value as? SyncNotice.WhichPet ?: return
        graph.repository.keep(deviceId)
        receive(asked.remote)
    }

    private suspend fun receive(packet: SyncPacket) {
        val local = graph.repository.packet()
        notices.value = when (val decision = graph.repository.receive(packet)) {
            is SyncDecision.NeedsUpdate -> SyncNotice.UpdateNeeded(here = decision.localIsOlder)
            SyncDecision.AskWhichPet -> SyncNotice.WhichPet(local, packet).takeUnless { graph.profile.isWatch }
            else -> null
        }
        received[packet.deviceId] = packet.sentAtEpochMs
    }

    private suspend fun remotePackets(): List<SyncPacket> {
        val here = nodes.localNode.await().id
        val uri = Uri.Builder().scheme(PutDataRequest.WEAR_URI_SCHEME).path(PATH).build()
        val items = data.getDataItems(uri).await()
        return try {
            items.filter { it.uri.host != here }.mapNotNull { item ->
                DataMapItem.fromDataItem(item).dataMap.getAsset(PACKET)
                    ?.let { data.getFdForAsset(it).await().inputStream }
                    ?.use(::unzip)
            }
        } finally {
            items.release()
        }
    }

    private suspend fun <T> attempt(work: suspend () -> T): T? = try {
        work()
    } catch (error: ApiException) {
        Log.i(TAG, "no data layer: ${error.statusCode}")
        null
    } catch (error: IOException) {
        Log.w(TAG, "transfer failed", error)
        null
    } catch (error: SerializationException) {
        Log.w(TAG, "unreadable packet", error)
        null
    }

    private fun fingerprint(packet: SyncPacket): Any = listOf(
        packet.appVersion,
        packet.contentHash,
        packet.pairing,
        packet.warped,
        packet.keep,
        packet.save?.pet?.lifeId.takeIf { packet.save?.sync == null },
        packet.save?.sync?.actions?.map { it.action.uuid },
    )

    companion object {
        const val PATH = "/pet"
        const val WATCH_CAPABILITY = "digital_pet_watch"
        private const val PACKET = "packet"
        private val ALREADY_ANNOUNCED = setOf(WearableStatusCodes.DUPLICATE_CAPABILITY, WearableStatusCodes.UNKNOWN_CAPABILITY)
        private const val TAG = "PetSync"
        private const val TIMEOUT_MS = 3_000L
        private const val REACHABLE_FOR_MS = 5_000L

        internal fun zip(packet: SyncPacket): ByteArray = ByteArrayOutputStream().also { bytes ->
            GZIPOutputStream(bytes).use {
                it.write(SaveCodec.json.encodeToString(SyncPacket.serializer(), packet).encodeToByteArray())
            }
        }.toByteArray()

        internal fun unzip(input: InputStream): SyncPacket =
            SaveCodec.json.decodeFromJsonElement(
                SyncPacket.serializer(),
                upToDate(SaveCodec.json.parseToJsonElement(GZIPInputStream(input).readBytes().decodeToString()).jsonObject),
            )

        private fun upToDate(packet: JsonObject): JsonObject =
            (packet["save"] as? JsonObject)?.let { JsonObject(packet + ("save" to SaveCodec.migrated(it))) } ?: packet

        internal fun unzip(bytes: ByteArray): SyncPacket = unzip(ByteArrayInputStream(bytes))
    }
}
