package com.egelon.digitalpet.core.engine

import com.egelon.digitalpet.core.model.ActivePeriod
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val MINUTES_PER_HOUR = 60
private const val LIGHTS_WINDOW = 30
private val STAGES_WITHOUT_BEDTIME = setOf("EGG", "BABY")

internal val HoursToDistances = Migration(fromVersion = 1) { save ->
    val sync = save["sync"] as? JsonObject
    val migrated = JsonObject(save + ("pet" to withDistances(save.getValue("pet").jsonObject)))
    if (sync == null) {
        migrated
    } else {
        val base = withDistances(sync.getValue("basePet").jsonObject)
        JsonObject(migrated + ("sync" to JsonObject(sync + ("basePet" to base))))
    }
}

private fun withDistances(pet: JsonObject): JsonObject {
    val params = pet.getValue("params").jsonObject
    val hasBedtime = pet.getValue("stage").jsonPrimitive.content !in STAGES_WITHOUT_BEDTIME
    fun minuteOf(hour: String) = params.getValue(hour).jsonPrimitive.int * MINUTES_PER_HOUR
    val wakesLater = if (hasBedtime) maxOf(0, minuteOf("wakeHour") - ActivePeriod.DEFAULT.from) else 0
    val sleepsEarlier = if (hasBedtime) maxOf(LIGHTS_WINDOW, ActivePeriod.DEFAULT.to - minuteOf("sleepHour")) else 0
    val distances = mapOf("wakesLater" to JsonPrimitive(wakesLater), "sleepsEarlier" to JsonPrimitive(sleepsEarlier))
    return JsonObject(pet + ("schemaVersion" to JsonPrimitive(2)) + ("params" to JsonObject(params - "wakeHour" - "sleepHour" + distances)))
}
