package com.egelon.digitalpet.shared

import com.egelon.digitalpet.core.engine.SyncDecision
import com.egelon.digitalpet.core.model.Action
import com.egelon.digitalpet.core.model.DebugChange
import com.egelon.digitalpet.core.model.EventName
import com.egelon.digitalpet.core.model.HOUR_MS
import com.egelon.digitalpet.core.model.MINUTE_MS
import com.egelon.digitalpet.core.model.Stage
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PetRepositoryTest {
    private val clock = TestClock(10 * HOUR_MS)

    private inner class Device(val name: String, allowDebug: Boolean = true) {
        val outcomes = mutableListOf<Outcome>()
        val store = MemoryStore(StoredSave(deviceId = name))
        val repository = PetRepository(store, { TestGame.game }, { clock }, allowDebug, 1) { _, outcome ->
            outcome?.let(outcomes::add)
        }
        private var ids = 0

        suspend fun newEgg() = repository.submit(Action.NewEgg("PIP", "$name-egg-${ids++}"))
        suspend fun feed() = repository.submit(Action.Do("classic:meal", "$name-meal-${ids++}"))
        fun save() = requireNotNull(repository.snapshot.value?.save)
    }

    private suspend fun exchange(first: Device, second: Device) = repeat(4) {
        second.repository.receive(first.repository.packet())
        first.repository.receive(second.repository.packet())
    }

    @Test
    fun `there is no pet before the first egg`() = runTest {
        val device = Device("watch")
        assertNull(device.repository.refresh().pet)
        assertNull(device.feed())
        assertNotNull(device.newEgg())
        assertEquals(Stage.EGG, device.save().pet.stage)
        assertEquals(1, device.save().record.lives.size)
    }

    @Test
    fun `refresh catches up and reports events`() = runTest {
        val device = Device("watch")
        device.newEgg()
        clock.time += HOUR_MS
        device.repository.refresh()
        assertEquals(Stage.BABY, device.save().pet.stage)
        assertTrue(device.outcomes.last().step.events.any { it.name == EventName.Hatched })
        assertEquals(1, device.save().record.petsRaised)
    }

    @Test
    fun `a debug edit is refused in release builds and stops syncing in debug builds`() = runTest {
        val edit = Action.Debug(DebugChange.SetStage(Stage.ADULT), "edit")
        val release = Device("release", allowDebug = false)
        release.newEgg()
        assertNull(release.repository.submit(edit))
        val debug = Device("debug")
        debug.newEgg()
        assertNotNull(debug.repository.submit(edit))
        assertTrue(debug.repository.packet().warped)
    }

    @Test
    fun `setting the clock back does nothing`() = runTest {
        val device = Device("watch")
        device.newEgg()
        val before = device.save().pet
        clock.time -= 5 * HOUR_MS
        device.repository.refresh()
        assertEquals(before, device.save().pet)
    }

    @Test
    fun `a phone without a pet takes the watch's pet, and both stay the same`() = runTest {
        val watch = Device("watch")
        val phone = Device("phone")
        watch.newEgg()
        phone.repository.refresh()
        exchange(watch, phone)
        assertEquals(watch.save().pet, phone.save().pet)
        clock.time += 90 * MINUTE_MS
        watch.feed()
        clock.time += MINUTE_MS
        phone.feed()
        clock.time += 5 * MINUTE_MS
        exchange(watch, phone)
        assertEquals(watch.save().pet, phone.save().pet)
        assertEquals(watch.save().record, phone.save().record)
        assertEquals(watch.save().sync, phone.save().sync)
    }

    @Test
    fun `two pets ask which one stays`() = runTest {
        val watch = Device("watch")
        val phone = Device("phone")
        watch.newEgg()
        phone.newEgg()
        assertEquals(SyncDecision.AskWhichPet, phone.repository.receive(watch.repository.packet()))
        phone.repository.keep("watch")
        exchange(phone, watch)
        assertEquals("watch-egg-0", phone.save().pet.lifeId)
        assertEquals(watch.save(), phone.save())
        assertEquals(2, phone.save().record.lives.size)
    }

    @Test
    fun `different content waits for an update`() = runTest {
        val watch = Device("watch")
        val phone = Device("phone")
        watch.newEgg()
        phone.repository.refresh()
        val decision = phone.repository.receive(watch.repository.packet().copy(appVersion = 2))
        assertEquals(SyncDecision.NeedsUpdate(localIsOlder = true), decision)
    }

    @Test
    fun `a warped device takes the other copy`() = runTest {
        val watch = Device("watch")
        val phone = Device("phone")
        watch.newEgg()
        exchange(watch, phone)
        phone.repository.submit(Action.Debug(DebugChange.SetStage(Stage.ADULT), "edit"))
        exchange(watch, phone)
        assertEquals(Stage.EGG, phone.save().pet.stage)
        assertEquals(watch.save().pet, phone.save().pet)
    }

    private suspend fun due(watch: Device) {
        clock.time = TestGame.game.simulation.nextEventAt(watch.save().pet, clock.now())
        watch.outcomes.clear()
    }

    private fun Device.events() = outcomes.flatMap { it.step.events }.map { it.name to it.reason }

    @Test
    fun `a call that comes due while the other device's copy is merged is still a call, once`() = runTest {
        val watch = Device("watch")
        val phone = Device("phone")
        watch.newEgg()
        phone.repository.refresh()
        exchange(watch, phone)
        due(watch)
        watch.repository.refresh()
        val packet = phone.repository.packet()
        due(watch)
        assertEquals(SyncDecision.MergeLogs, watch.repository.receive(packet))
        assertEquals(1, watch.events().count { it.first == EventName.Called })
        watch.repository.receive(packet)
        watch.repository.refresh()
        assertEquals(1, watch.events().count { it.first == EventName.Called })
    }

    @Test
    fun `a call the other device has answered is not repeated`() = runTest {
        val watch = Device("watch")
        val phone = Device("phone")
        watch.newEgg()
        phone.repository.refresh()
        exchange(watch, phone)
        due(watch)
        watch.repository.refresh()
        due(watch)
        phone.feed()
        clock.time += 1_000
        watch.repository.receive(phone.repository.packet())
        assertEquals(phone.save().pet, watch.save().pet)
        assertEquals(0, watch.events().count { it.first == EventName.Called })
    }
}
