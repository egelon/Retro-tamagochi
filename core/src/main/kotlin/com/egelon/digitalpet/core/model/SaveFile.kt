package com.egelon.digitalpet.core.model

import kotlinx.serialization.Serializable

@Serializable
data class SaveFile(
    val pet: PetState,
    val record: PlayerRecord,
    val sync: SyncLog? = null,
)
