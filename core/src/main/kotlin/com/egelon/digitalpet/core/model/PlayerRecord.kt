package com.egelon.digitalpet.core.model

import kotlinx.serialization.Serializable

const val RECORD_SCHEMA_VERSION = 1

@Serializable
enum class Ending { DIED, RELEASED }

@Serializable
data class StageEntry(val species: String, val atEpochMs: Long)

@Serializable
data class Life(
    val lifeId: String,
    val parentLifeId: String?,
    val name: String = "",
    val generation: Int,
    val rulesetId: String,
    val stages: List<StageEntry>,
    val bornEpochMs: Long,
    val endedEpochMs: Long? = null,
    val ending: Ending? = null,
    val ageDays: Int = 0,
)

@Serializable
data class PlayerRecord(
    val schemaVersion: Int = RECORD_SCHEMA_VERSION,
    val petsRaised: Int = 0,
    val bestAgeDays: Int = 0,
    val lives: List<Life> = emptyList(),
)
