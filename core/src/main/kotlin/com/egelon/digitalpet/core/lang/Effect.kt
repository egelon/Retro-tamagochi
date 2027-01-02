package com.egelon.digitalpet.core.lang

import com.egelon.digitalpet.core.model.EventName
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
sealed interface Effect {
    @Serializable
    @SerialName("add")
    data class Add(val name: String, val by: Int, val min: Int? = null, val max: Int? = null) : Effect

    @Serializable
    @SerialName("set")
    data class Set(val name: String, val value: Int) : Effect

    @Serializable
    @SerialName("if")
    data class If(
        val cond: Condition,
        val then: List<Effect>,
        @SerialName("else") val otherwise: List<Effect> = emptyList(),
    ) : Effect

    @Serializable
    @SerialName("emit")
    data class Emit(val event: EventName) : Effect

    @Serializable
    @SerialName("code")
    data class Code(val id: String) : Effect
}
