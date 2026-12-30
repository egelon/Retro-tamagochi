package com.egelon.digitalpet.shared

import android.app.Activity
import android.app.Application
import android.os.Bundle
import java.util.concurrent.atomic.AtomicInteger

class OpenApp(private val homeActivity: Class<out Activity>) : Application.ActivityLifecycleCallbacks {
    private val started = AtomicInteger()

    val isOpen: Boolean get() = started.get() > 0

    override fun onActivityStarted(activity: Activity) {
        if (homeActivity.isInstance(activity)) started.incrementAndGet()
    }

    override fun onActivityStopped(activity: Activity) {
        if (homeActivity.isInstance(activity)) started.decrementAndGet()
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

    override fun onActivityResumed(activity: Activity) = Unit

    override fun onActivityPaused(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

    override fun onActivityDestroyed(activity: Activity) = Unit
}
