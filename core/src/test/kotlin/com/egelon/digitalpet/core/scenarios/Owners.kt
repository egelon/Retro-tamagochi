package com.egelon.digitalpet.core.scenarios

import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.UNITS_PER_HEART

fun PetState.full(): PetState = copy(
    hunger = 15,
    happy = 15,
    hungerTimer = params.hungerInterval,
    happyTimer = params.happyInterval,
    poopTimer = 180,
)

fun Scenario.perfectCare() {
    if (pet.sick) act("classic:medicine")
    if (pet.isMisbehaving) act("classic:discipline")
    if (pet.poops > 0) act("classic:flush")
    if (pet.asleep) {
        if (pet.lightsOn) act("classic:lights-off")
        return
    }
    if (pet.hunger < UNITS_PER_HEART * 2) act("classic:meal")
    if (pet.happy < UNITS_PER_HEART * 2) play("classic:left-right", score = 5)
}
