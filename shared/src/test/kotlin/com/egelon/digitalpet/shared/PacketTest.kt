package com.egelon.digitalpet.shared

import com.egelon.digitalpet.core.engine.PairingRules
import com.egelon.digitalpet.core.engine.SyncDecision
import com.egelon.digitalpet.core.engine.SyncPacket
import com.egelon.digitalpet.core.model.Action
import com.egelon.digitalpet.core.model.PlayerRecord
import com.egelon.digitalpet.core.model.SaveFile
import com.egelon.digitalpet.shared.sync.PetSync
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import org.junit.Assert.assertEquals
import org.junit.Test

class PacketTest {
    private val now = TestClock(0).now()
    private val pet = TestGame.game.simulation.start(Action.NewEgg("PIP", "a"), now).state
    private val here = SyncPacket("phone", 4, "new", 1, save = SaveFile(pet, PlayerRecord()))

    @Test
    fun `a packet survives the trip`() = assertEquals(here, PetSync.unzip(PetSync.zip(here)))

    @Test
    fun `a packet from the older app asks for an update`() {
        val save = TestGame.root.resolve("core/src/test/resources/saves/v1/paired.json").readText()
        val text = """{"deviceId":"watch","appVersion":3,"contentHash":"old","sentAtEpochMs":1,"save":$save}"""
        val zipped = ByteArrayOutputStream().also { bytes -> GZIPOutputStream(bytes).use { it.write(text.encodeToByteArray()) } }
        val packet = PetSync.unzip(zipped.toByteArray())
        assertEquals(90, packet.save?.pet?.params?.sleepsEarlier)
        assertEquals(SyncDecision.NeedsUpdate(localIsOlder = false), PairingRules.decide(here, packet, now))
    }
}
