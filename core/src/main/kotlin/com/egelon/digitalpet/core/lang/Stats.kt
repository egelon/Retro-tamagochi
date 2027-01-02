package com.egelon.digitalpet.core.lang

import com.egelon.digitalpet.core.model.METER_FULL
import com.egelon.digitalpet.core.model.PetState

class StatDef(
    val name: String,
    val range: (PetState) -> IntRange,
    val get: (PetState) -> Int,
    private val put: (PetState, Int) -> PetState,
) {
    fun set(state: PetState, value: Int): PetState = put(state, value.coerceIn(range(state)))
}

class FlagDef(
    val name: String,
    val get: (PetState) -> Boolean,
    val set: ((PetState, Boolean) -> PetState)?,
)

object Stats {
    private const val COUNTER_MAX = 9999
    private val meter: (PetState) -> IntRange = { 0..METER_FULL }
    private val counter: (PetState) -> IntRange = { 0..COUNTER_MAX }

    private val statList = listOf(
        StatDef("hunger", meter, { it.hunger }) { s, v -> s.copy(hunger = v) },
        StatDef("happy", meter, { it.happy }) { s, v -> s.copy(happy = v) },
        StatDef("weight", { it.params.minWeight..it.params.maxWeight }, { it.weight }) { s, v -> s.copy(weight = v) },
        StatDef("age", { 0..99 }, { it.age }) { s, v -> s.copy(age = v) },
        StatDef("discipline", meter, { it.discipline }) { s, v -> s.copy(discipline = v) },
        StatDef("careMistakes", meter, { it.careMistakes }) { s, v -> s.copy(careMistakes = v) },
        StatDef("disciplineMistakes", meter, { it.disciplineMistakes }) { s, v -> s.copy(disciplineMistakes = v) },
        StatDef("adultCareMistakes", meter, { it.adultCareMistakes }) { s, v -> s.copy(adultCareMistakes = v) },
        StatDef("poops", { 0..99 }, { it.poops }) { s, v -> s.copy(poops = v) },
        StatDef("dosesLeft", { 0..99 }, { it.dosesLeft }) { s, v -> s.copy(dosesLeft = v) },
        StatDef("sicknessesThisStage", { 0..99 }, { it.sicknessesThisStage }) { s, v -> s.copy(sicknessesThisStage = v) },
        StatDef("hungerTimer", counter, { it.hungerTimer }) { s, v -> s.copy(hungerTimer = v) },
        StatDef("happyTimer", counter, { it.happyTimer }) { s, v -> s.copy(happyTimer = v) },
        StatDef("poopTimer", counter, { it.poopTimer }) { s, v -> s.copy(poopTimer = v) },
        StatDef("evolutionTimer", counter, { it.evolutionTimer }) { s, v -> s.copy(evolutionTimer = v) },
        StatDef("sickCounter", counter, { it.sickCounter }) { s, v -> s.copy(sickCounter = v) },
        StatDef("neglect", counter, { it.neglect }) { s, v -> s.copy(neglect = v) },
        StatDef("careCall", counter, { it.careCall }) { s, v -> s.copy(careCall = v) },
        StatDef("disciplineCall", counter, { it.disciplineCall }) { s, v -> s.copy(disciplineCall = v) },
        StatDef("disciplineCountdown", counter, { it.disciplineCountdown }) { s, v -> s.copy(disciplineCountdown = v) },
        StatDef("disciplineGate", meter, { it.disciplineGate }) { s, v -> s.copy(disciplineGate = v) },
        StatDef("lightsCounter", counter, { it.lightsCounter }) { s, v -> s.copy(lightsCounter = v) },
        StatDef("napTimer", counter, { it.napTimer }) { s, v -> s.copy(napTimer = v) },
        StatDef("wokenFor", counter, { it.wokenFor }) { s, v -> s.copy(wokenFor = v) },
        StatDef("napLength", counter, { it.napLength }) { s, v -> s.copy(napLength = v) },
    )

    private val flagList = listOf(
        FlagDef("sick", { it.sick }) { s, v -> s.copy(sick = v) },
        FlagDef("asleep", { it.asleep }) { s, v -> s.copy(asleep = v) },
        FlagDef("lightsOn", { it.lightsOn }) { s, v -> s.copy(lightsOn = v) },
        FlagDef("lastFedSnack", { it.lastFedSnack }) { s, v -> s.copy(lastFedSnack = v) },
        FlagDef("willLayEgg", { it.willLayEgg }) { s, v -> s.copy(willLayEgg = v) },
        FlagDef("laidEgg", { it.laidEgg }) { s, v -> s.copy(laidEgg = v) },
        FlagDef("misbehaving", { it.isMisbehaving }, null),
        FlagDef("paused", { it.isPaused }, null),
        FlagDef("alive", { it.isAlive }, null),
    )

    val stats: Map<String, StatDef> = statList.associateBy { it.name }
    val flags: Map<String, FlagDef> = flagList.associateBy { it.name }
}
