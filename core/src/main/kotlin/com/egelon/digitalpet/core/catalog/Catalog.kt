package com.egelon.digitalpet.core.catalog

object Catalog {
    val minuteRules: List<MinuteRule> = listOf(
        Egg, Dead, StrokeCooldown, SnackDigestion, SleepFreeze, WokenTimer, NapTimer, NeedTimers,
        CallWindows, PoopTimer, Neglect, SickCounter, EvolutionTimer,
    )
    val schedulerChecks: List<SchedulerCheck> = listOf(
        Bedtime, Death, Evolution, Poop, Sickness, Hunger, Happy, Discipline, CallTimeouts,
    )
    val activities: List<CodeActivity> = listOf(DisciplineActivity, LightsActivity)
    val games: List<MiniGame<*>> = listOf(LeftRight, HigherLower, PoopJump, Rocket)
    val conditions: List<CustomCondition> = emptyList()
    val effects: List<CustomEffect> = listOf(ClearCallIfMetersFilled, Recover)
    val screenEffects: List<ScreenEffect> = listOf(Fade, Wipe, Invert, Flash, Shake)

    private val minuteRulesById = minuteRules.associateBy { it.id }
    private val schedulerChecksById = schedulerChecks.associateBy { it.id }
    private val activitiesById = activities.associateBy { it.id }
    private val gamesById = games.associateBy { it.id }
    private val conditionsById = conditions.associateBy { it.id }
    private val effectsById = effects.associateBy { it.id }
    private val screenEffectsById = screenEffects.associateBy { it.id }

    fun minuteRule(id: String): MinuteRule = minuteRulesById.getValue(id)
    fun schedulerCheck(id: String): SchedulerCheck = schedulerChecksById.getValue(id)
    fun activity(id: String): CodeActivity = activitiesById.getValue(id)
    fun game(id: String): MiniGame<*> = gamesById.getValue(id)
    fun condition(id: String): CustomCondition = conditionsById.getValue(id)
    fun effect(id: String): CustomEffect = effectsById.getValue(id)
    fun screenEffect(id: String): ScreenEffect = screenEffectsById.getValue(id)
}
