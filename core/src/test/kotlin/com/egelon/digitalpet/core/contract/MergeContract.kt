package com.egelon.digitalpet.core.contract

import com.egelon.digitalpet.core.TestContent
import com.egelon.digitalpet.core.engine.Merge
import com.egelon.digitalpet.core.engine.Pairing
import com.egelon.digitalpet.core.engine.PairingRules
import com.egelon.digitalpet.core.engine.SyncDecision
import com.egelon.digitalpet.core.engine.SyncPacket
import com.egelon.digitalpet.core.engine.after
import com.egelon.digitalpet.core.model.Action
import com.egelon.digitalpet.core.model.ActivePeriod
import com.egelon.digitalpet.core.model.DAY_MS
import com.egelon.digitalpet.core.model.DayKind
import com.egelon.digitalpet.core.model.Ending
import com.egelon.digitalpet.core.model.GameResult
import com.egelon.digitalpet.core.model.HOUR_MS
import com.egelon.digitalpet.core.model.LoggedAction
import com.egelon.digitalpet.core.model.MINUTE_MS
import com.egelon.digitalpet.core.model.Now
import com.egelon.digitalpet.core.model.PlayerRecord
import com.egelon.digitalpet.core.model.SaveFile
import com.egelon.digitalpet.core.model.SyncLog
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MergeContract {
    private val simulation = TestContent.simulation
    private val merge = Merge(simulation)
    private val birth = Now(20_000 * DAY_MS + 9 * HOUR_MS + 20_000, 60)

    private fun base(): SyncLog {
        val step = simulation.start(Action.NewEgg("PIP", "life"), birth)
        return SyncLog(step.state, PlayerRecord().after(step))
    }

    private fun randomActions(random: Random, device: String, count: Int, fromMs: Long, toMs: Long) = List(count) { index ->
        val uuid = "$device-$fromMs-$index"
        val action = when (random.nextInt(9)) {
            0 -> Action.Do("classic:snack", uuid)
            1 -> Action.Do("classic:flush", uuid)
            2 -> Action.Do("classic:medicine", uuid)
            3 -> Action.Do("classic:lights-off", uuid)
            4 -> Action.FinishGame("classic:left-right", GameResult(random.nextInt(6)), uuid)
            5 -> Action.StartGame("classic:left-right", uuid)
            6 -> if (random.nextInt(6) == 0) Action.NewEgg("ZED", uuid, TestContent.content.rulesets.keys.random(random)) else Action.Do("classic:discipline", uuid)
            7 -> Action.SetActivePeriod(
                DayKind.entries.random(random),
                ActivePeriod.DEFAULT.startingAt(random.nextInt(48) * ActivePeriod.STEP),
                uuid,
            )
            else -> Action.Do("classic:meal", uuid)
        }
        LoggedAction(action, Now(random.nextLong(fromMs, toMs), 60), device)
    }

    @Test
    fun orderAndDirectionDoNotMatter() = repeat(20) { seed ->
        val random = Random(seed)
        val base = base()
        val end = Now(birth.epochMs + 2 * DAY_MS, 60)
        val watch = randomActions(random, "watch", 40, birth.epochMs, end.epochMs)
        val phone = randomActions(random, "phone", 40, birth.epochMs, end.epochMs)
        val first = merge.merge(base.copy(actions = watch), base.copy(actions = phone.shuffled(random)))
        val second = merge.merge(base.copy(actions = phone), base.copy(actions = watch.shuffled(random)))
        assertEquals(first, second)
        assertEquals(merge.replay(first, end), merge.replay(second, end))
        val halves = merge.merge(merge.merge(base.copy(actions = watch), base.copy(actions = phone.take(20))), base.copy(actions = phone.drop(20)))
        assertEquals(merge.replay(first, end), merge.replay(halves, end))
    }

    @Test
    fun devicesConvergeOverSeveralMeetings() = repeat(20) { seed ->
        val random = Random(seed)
        var watch = SaveFile(base().basePet, base().baseRecord, base())
        var phone = watch
        var unsplit = base()
        var from = birth.epochMs
        repeat(4) {
            val until = from + 9 * HOUR_MS
            val onWatch = randomActions(random, "watch", 10, from, until)
            val onPhone = randomActions(random, "phone", 10, from, until)
            unsplit = unsplit.copy(actions = unsplit.actions + onWatch + onPhone)
            val watchLog = watch.sync!!.let { it.copy(actions = it.actions + onWatch) }
            val phoneLog = phone.sync!!.let { it.copy(actions = it.actions + onPhone) }
            val meeting = Now(until + 5 * MINUTE_MS, 60)
            watch = merge.apply(watch.copy(sync = watchLog), phoneLog, until, meeting).save
            phone = merge.apply(phone.copy(sync = phoneLog), watch.sync!!, until, meeting).save
            watch = merge.apply(watch, phone.sync!!, until, meeting).save
            phone = merge.apply(phone, watch.sync!!, until, meeting).save
            assertEquals(watch.pet, phone.pet)
            assertEquals(watch.record, phone.record)
            val whole = merge.replay(unsplit, meeting)
            assertEquals(whole.pet, watch.pet)
            assertEquals(whole.record, watch.record)
            from = meeting.epochMs + MINUTE_MS
        }
        assertTrue(watch.sync!!.actions.size < 40)
    }

    @Test
    fun doubleFeedingIsRefusedOnReplay() {
        val full = base().let { it.copy(basePet = simulation.advanceTo(it.basePet, Now(birth.epochMs + 70 * MINUTE_MS, 60)).state.copy(hunger = 12, sick = false, sickCounter = 500, asleep = false)) }
        val at = full.basePet.lastProcessedEpochMs
        fun meal(device: String, offset: Long) = LoggedAction(Action.Do("classic:meal", "$device-meal"), Now(at + offset, 60), device)
        val merged = merge.merge(full.copy(actions = listOf(meal("watch", 1_000))), full.copy(actions = listOf(meal("phone", 2_000))))
        assertEquals(15, merge.replay(merged, Now(at + 3_000, 60)).pet.hunger)
        assertEquals(full.basePet.weight + 1, merge.replay(merged, Now(at + 3_000, 60)).pet.weight)
    }

    private val now = Now(birth.epochMs + DAY_MS, 60)

    private fun packet(id: String, save: SaveFile?, pairing: Pairing? = null, version: Int = 1, warped: Boolean = false, keep: String? = null, last: Long = 0) =
        SyncPacket(id, version, "hash", now.epochMs, pairing, save, last, warped, keep)

    private fun save(uuid: String, paired: Boolean = false): SaveFile {
        val step = simulation.start(Action.NewEgg("PIP", uuid), birth)
        val record = PlayerRecord().after(step)
        return SaveFile(step.state, record, SyncLog(step.state, record).takeIf { paired })
    }

    @Test
    fun firstPairing() {
        val watch = packet("watch", save("a"))
        val phone = packet("phone", null)
        assertEquals(SyncDecision.Lead, PairingRules.decide(watch, phone, now))
        assertEquals(SyncDecision.Wait, PairingRules.decide(phone, watch, now))
        val paired = packet("watch", save("a", paired = true), Pairing("pair", "phone", now.epochMs))
        assertEquals(SyncDecision.Adopt, PairingRules.decide(phone, paired, now))
        assertEquals(SyncDecision.Wait, PairingRules.decide(paired, phone, now))
        val adopted = packet("phone", save("a", paired = true), Pairing("pair", "watch", now.epochMs))
        assertEquals(SyncDecision.MergeLogs, PairingRules.decide(paired, adopted, now))
    }

    @Test
    fun twoPetsAskThePlayer() {
        val watch = packet("watch", save("a"))
        val phone = packet("phone", save("b"))
        assertEquals(SyncDecision.AskWhichPet, PairingRules.decide(watch, phone, now))
        assertEquals(SyncDecision.Wait, PairingRules.decide(watch.copy(keep = "phone"), phone, now))
        assertEquals(SyncDecision.Lead, PairingRules.decide(phone, watch.copy(keep = "phone"), now))
        val led = PairingRules.lead(phone.save!!, watch, samePair = false, now = now)
        assertEquals(setOf("a", "b"), led.record.lives.map { it.lifeId }.toSet())
        assertEquals(Ending.RELEASED, led.record.lives.first { it.lifeId == "a" }.ending)
        assertEquals(null, led.record.lives.first { it.lifeId == "b" }.ending)
    }

    @Test
    fun differentVersionsWait() {
        val watch = packet("watch", save("a"), version = 2)
        val phone = packet("phone", save("b"), version = 1)
        assertEquals(SyncDecision.NeedsUpdate(localIsOlder = false), PairingRules.decide(watch, phone, now))
        assertEquals(SyncDecision.NeedsUpdate(localIsOlder = true), PairingRules.decide(phone, watch, now))
    }

    @Test
    fun aWarpedDeviceTakesTheOtherCopy() {
        val pair = Pairing("pair", "phone", 5)
        val watch = packet("watch", save("a", paired = true), pair, warped = true)
        val phone = packet("phone", save("a", paired = true), pair.copy(partnerId = "watch"))
        assertEquals(SyncDecision.Adopt, PairingRules.decide(watch, phone, now))
        assertEquals(SyncDecision.Wait, PairingRules.decide(phone, watch, now))
    }

    @Test
    fun monthsApartKeepTheMostRecentCopy() {
        val later = Now(now.epochMs + 40 * DAY_MS, 60)
        val pair = Pairing("pair", "phone", 5)
        val watch = packet("watch", save("a", paired = true), pair, last = 10)
        val phone = packet("phone", save("a", paired = true), pair.copy(partnerId = "watch"), last = 20)
        assertEquals(SyncDecision.Wait, PairingRules.decide(watch, phone, later))
        assertEquals(SyncDecision.Lead, PairingRules.decide(phone, watch, later))
    }
}
