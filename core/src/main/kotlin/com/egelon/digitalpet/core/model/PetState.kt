package com.egelon.digitalpet.core.model

import kotlinx.serialization.Serializable

const val PET_SCHEMA_VERSION = 2
const val METER_FULL = 15
const val UNITS_PER_HEART = 4
const val HEARTS = 4

@Serializable
enum class Stage { EGG, BABY, CHILD, TEEN, ADULT, DEAD }

@Serializable
data class PetParams(
    val wakesLater: Int,
    val sleepsEarlier: Int,
    val hungerInterval: Int,
    val happyInterval: Int,
    val sicknessTime: Int,
    val medicineDoses: Int,
    val minWeight: Int,
    val maxWeight: Int,
    val evolutionTime: Int,
    val disciplineCountdown: Int,
    val initialDiscipline: Int,
    val gameThreshold: Int,
    val gameDelayWin: Int,
    val gameDelayLoss: Int,
    val bitesPerMeal: Int,
)

@Serializable
data class PetState(
    val schemaVersion: Int = PET_SCHEMA_VERSION,
    val rulesetId: String,
    val species: String,
    val stage: Stage,
    val params: PetParams,
    val hunger: Int = 1,
    val happy: Int = 1,
    val weight: Int = 5,
    val age: Int = 0,
    val discipline: Int = 0,
    val careMistakes: Int = 0,
    val disciplineMistakes: Int = 0,
    val adultCareMistakes: Int = 0,
    val poops: Int = 0,
    val sick: Boolean = false,
    val dosesLeft: Int = 0,
    val sicknessesThisStage: Int = 0,
    val asleep: Boolean = false,
    val lightsOn: Boolean = true,
    val lastFedSnack: Boolean = false,
    val willLayEgg: Boolean = false,
    val laidEgg: Boolean = false,
    val hungerTimer: Int = 0,
    val happyTimer: Int = 0,
    val poopTimer: Int = 0,
    val evolutionTimer: Int = 0,
    val sickCounter: Int = 0,
    val neglect: Int = 0,
    val careCall: Int = 0,
    val disciplineCall: Int = 0,
    val disciplineCountdown: Int = 0,
    val disciplineGate: Int = 0,
    val lightsCounter: Int = 0,
    val lightsMistakeBooked: Boolean = false,
    val napTimer: Int = 0,
    val napLength: Int = 0,
    val rngSeed: Long = 0,
    val vars: Map<String, Int> = emptyMap(),
    val lastProcessedEpochMs: Long,
    val lifeId: String,
    val parentLifeId: String? = null,
    val name: String = "",
    val pausedAtEpochMs: Long? = null,
    val activePeriods: ActivePeriods = ActivePeriods(),
    val lastMorningDay: Long = 0,
    val wokenFor: Int = 0,
) {
    val isAlive: Boolean get() = stage != Stage.EGG && stage != Stage.DEAD
    val isAwake: Boolean get() = isAlive && !asleep
    val isBaby: Boolean get() = stage == Stage.BABY
    val isNapping: Boolean get() = isBaby && napTimer == 0 && napLength > 0
    val napIsOver: Boolean get() = isBaby && asleep && napTimer == 0 && napLength == 0
    val isWoken: Boolean get() = wokenFor > 0
    val isPaused: Boolean get() = pausedAtEpochMs != null
    val isMisbehaving: Boolean get() = disciplineCall != 0
}

fun heartsOf(units: Int): Int =
    if (units >= METER_FULL) HEARTS else (units + 1) / UNITS_PER_HEART
