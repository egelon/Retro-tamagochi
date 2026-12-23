package com.egelon.digitalpet.wear

import android.app.Application
import com.egelon.digitalpet.shared.AppGraph
import com.egelon.digitalpet.shared.AppGraphOwner
import com.egelon.digitalpet.shared.AppProfile

class WearPetApplication : Application(), AppGraphOwner {
    override val graph by lazy {
        AppGraph(
            context = this,
            profile = AppProfile(
                isWatch = true,
                appVersion = packageManager.getPackageInfo(packageName, 0).longVersionCode.toInt(),
                homeActivity = MainActivity::class.java,
                onPictureChanged = {
                    PetTileService.requestUpdate(it)
                    PetComplicationService.requestUpdate(it)
                },
            ),
        )
    }

    override fun onCreate() {
        super.onCreate()
        graph
    }
}
