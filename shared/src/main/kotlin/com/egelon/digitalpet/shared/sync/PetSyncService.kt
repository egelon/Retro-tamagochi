package com.egelon.digitalpet.shared.sync

import com.egelon.digitalpet.shared.appGraph
import com.google.android.gms.wearable.CapabilityInfo
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.runBlocking

class PetSyncService : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) = runBlocking { appGraph.sync.pull() }

    override fun onCapabilityChanged(capability: CapabilityInfo) = runBlocking { appGraph.sync.connectionChanged() }
}
