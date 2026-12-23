package com.egelon.digitalpet.core.engine

import com.egelon.digitalpet.core.content.Pet
import com.egelon.digitalpet.core.model.METER_FULL
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.ResetOn
import com.egelon.digitalpet.core.model.Stage

fun isOldAge(s: PetState, ctx: RuleCtx): Boolean =
    s.stage == Stage.ADULT && s.evolutionTimer == 0 && ctx.content.pet(s.species).isFinal

fun withCareMistake(s: PetState, ctx: RuleCtx): PetState = s.copy(
    careMistakes = minOf(METER_FULL, s.careMistakes + 1),
    adultCareMistakes = if (isOldAge(s, ctx)) s.adultCareMistakes + 1 else s.adultCareMistakes,
)

fun careCallStart(s: PetState, ctx: RuleCtx): Int =
    if (s.isBaby) ctx.globals.careCallWindow + 1 - ctx.globals.babyCallWindow else 1

fun become(s: PetState, pet: Pet, ctx: RuleCtx): PetState {
    val params = pet.def.params
    return s.copy(
        species = pet.id,
        stage = pet.def.stage,
        params = params,
        sicknessesThisStage = 0,
        dosesLeft = minOf(s.dosesLeft, params.medicineDoses),
        evolutionTimer = params.evolutionTime,
        sickCounter = if (s.sick) s.sickCounter else params.sicknessTime,
        disciplineCountdown = params.disciplineCountdown,
        discipline = params.initialDiscipline,
        weight = s.weight.coerceIn(params.minWeight, params.maxWeight),
        vars = resetVars(s, ctx, ResetOn.EVOLVE),
    )
}

fun resetVars(s: PetState, ctx: RuleCtx, vararg reasons: ResetOn): Map<String, Int> =
    s.vars + ctx.ruleset.vars.filterValues { it.resetOn in reasons }.mapValues { it.value.default }
