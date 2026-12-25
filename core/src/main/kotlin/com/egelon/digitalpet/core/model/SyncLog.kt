package com.egelon.digitalpet.core.model

import kotlinx.serialization.Serializable

@Serializable
data class LoggedAction(val action: Action, val now: Now, val deviceId: String)

@Serializable
data class SyncLog(
    val basePet: PetState,
    val baseRecord: PlayerRecord,
    val actions: List<LoggedAction> = emptyList(),
)
