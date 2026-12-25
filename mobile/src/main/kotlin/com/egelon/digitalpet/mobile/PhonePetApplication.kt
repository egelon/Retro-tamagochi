package com.egelon.digitalpet.mobile

import android.app.Application
import androidx.core.content.pm.PackageInfoCompat
import com.egelon.digitalpet.shared.AppGraph
import com.egelon.digitalpet.shared.AppGraphOwner
import com.egelon.digitalpet.shared.AppProfile
import kotlinx.coroutines.launch

class PhonePetApplication : Application(), AppGraphOwner {
    override val graph: AppGraph by lazy {
        AppGraph(
            context = this,
            profile = AppProfile(
                isWatch = false,
                appVersion = PackageInfoCompat.getLongVersionCode(packageManager.getPackageInfo(packageName, 0)).toInt(),
                homeActivity = MainActivity::class.java,
                onPictureChanged = { context -> graph.scope.launch { PetWidget.show(context) } },
            ),
        )
    }

    override fun onCreate() {
        super.onCreate()
        graph
    }
}
