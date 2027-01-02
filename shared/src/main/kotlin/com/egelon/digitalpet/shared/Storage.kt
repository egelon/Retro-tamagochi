package com.egelon.digitalpet.shared

import android.content.Context
import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.dataStoreFile
import com.egelon.digitalpet.core.engine.Pairing
import com.egelon.digitalpet.core.engine.SaveCodec
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject

@Serializable
data class StoredSave(
    val deviceId: String = UUID.randomUUID().toString(),
    val save: JsonObject? = null,
    val pairing: Pairing? = null,
    val lastActionEpochMs: Long = 0,
    val warped: Boolean = false,
    val keep: String? = null,
)

@Serializable
enum class HomeLayoutKind { STRIP, PET_FIRST }

@Serializable
data class AppPreferences(
    val sound: Boolean? = null,
    val haptics: Boolean = true,
    val look: String? = null,
    val homeLayout: HomeLayoutKind = HomeLayoutKind.STRIP,
    val largePixels: Boolean = false,
    val welcomed: Boolean = false,
    val callsDeclined: Boolean = false,
)

private class JsonFile<T>(private val serializer: KSerializer<T>, override val defaultValue: T) : Serializer<T> {
    override suspend fun readFrom(input: InputStream): T = try {
        SaveCodec.json.decodeFromString(serializer, input.readBytes().decodeToString())
    } catch (error: SerializationException) {
        throw CorruptionException("unreadable file", error)
    }

    override suspend fun writeTo(t: T, output: OutputStream) {
        output.write(SaveCodec.json.encodeToString(serializer, t).encodeToByteArray())
    }
}

internal fun saveStore(context: Context, scope: CoroutineScope): DataStore<StoredSave> = DataStoreFactory.create(
    serializer = JsonFile(StoredSave.serializer(), StoredSave()),
    scope = scope,
    produceFile = { context.dataStoreFile("save.json") },
)

internal fun preferencesStore(context: Context, scope: CoroutineScope): DataStore<AppPreferences> = DataStoreFactory.create(
    serializer = JsonFile(AppPreferences.serializer(), AppPreferences()),
    scope = scope,
    produceFile = { context.dataStoreFile("preferences.json") },
)
