package com.egelon.digitalpet.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class EventName { Hatched, Called, Slept, Woke, Pooped, Evolved, LaidEgg, Died, Refused }

@Serializable
data class PetEvent(
    val name: EventName,
    val atEpochMs: Long,
    val lifeId: String,
    val species: String,
    val fromSpecies: String? = null,
    val reason: String? = null,
)

data class Step(
    val state: PetState,
    val events: List<PetEvent> = emptyList(),
    val before: PetState = state,
) {
    val refusal: PetEvent? get() = events.lastOrNull { it.name == EventName.Refused }
}
