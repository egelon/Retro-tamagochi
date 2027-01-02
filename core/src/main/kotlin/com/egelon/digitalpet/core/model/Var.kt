package com.egelon.digitalpet.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class ResetOn {
    @SerialName("never")
    NEVER,

    @SerialName("evolve")
    EVOLVE,

    @SerialName("death")
    DEATH,
}

@Serializable
data class Var(val default: Int, val max: Int, val resetOn: ResetOn)
