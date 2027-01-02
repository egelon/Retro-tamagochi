package com.egelon.digitalpet.core.lang

import com.egelon.digitalpet.core.model.Stage
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
sealed interface Condition {
    @Serializable
    @SerialName("stat")
    data class Stat(val name: String, val min: Int? = null, val max: Int? = null) : Condition

    @Serializable
    @SerialName("var")
    data class Var(val name: String, val min: Int? = null, val max: Int? = null) : Condition

    @Serializable
    @SerialName("flag")
    data class Flag(val name: String, @SerialName("is") val expected: Boolean = true) : Condition

    @Serializable
    @SerialName("hour")
    data class Hour(val from: Int, val to: Int) : Condition

    @Serializable
    @SerialName("stage")
    data class StageIs(val stage: Stage) : Condition

    @Serializable
    @SerialName("score")
    data class Score(val min: Int? = null, val max: Int? = null) : Condition

    @Serializable
    @SerialName("all")
    data class All(val of: List<Condition>) : Condition

    @Serializable
    @SerialName("any")
    data class AnyOf(val of: List<Condition>) : Condition

    @Serializable
    @SerialName("not")
    data class Not(val of: Condition) : Condition

    @Serializable
    @SerialName("chance")
    data class Chance(val percent: Int) : Condition

    @Serializable
    @SerialName("custom")
    data class Custom(val id: String) : Condition
}
