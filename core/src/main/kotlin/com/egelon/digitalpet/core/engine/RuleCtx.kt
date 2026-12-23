package com.egelon.digitalpet.core.engine

import com.egelon.digitalpet.core.catalog.Catalog
import com.egelon.digitalpet.core.content.Content
import com.egelon.digitalpet.core.content.Globals
import com.egelon.digitalpet.core.content.RulesetDef
import com.egelon.digitalpet.core.model.EventName
import com.egelon.digitalpet.core.model.PetEvent
import com.egelon.digitalpet.core.model.PetState
import com.egelon.digitalpet.core.model.hourOfDay

class RuleCtx(
    val content: Content,
    val catalog: Catalog,
    val ruleset: RulesetDef,
    val epochMs: Long,
    val utcOffsetMinutes: Int,
    val score: Int? = null,
) {
    val globals: Globals get() = ruleset.globals
    val hour: Int = hourOfDay(epochMs, utcOffsetMinutes)

    fun event(name: EventName, state: PetState, fromSpecies: String? = null, reason: String? = null): PetEvent =
        PetEvent(name, epochMs, state.lifeId, state.species, fromSpecies, reason)
}
