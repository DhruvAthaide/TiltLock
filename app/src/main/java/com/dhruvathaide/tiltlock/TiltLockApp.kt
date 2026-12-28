package com.dhruvathaide.tiltlock

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.dhruvathaide.tiltlock.security.UnlockSession

class TiltLockApp : Application() {

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(RelockOnBackground())
    }
}

/** Locks as soon as no activity of the app is visible, for example on Home or screen off. */
private class RelockOnBackground : Application.ActivityLifecycleCallbacks {

    private var startedActivities: Int = 0

    override fun onActivityStarted(activity: Activity) {
        startedActivities++
    }

    override fun onActivityStopped(activity: Activity) {
        startedActivities--
        // A rotation or theme change stops and restarts the activity without leaving the app.
        if (startedActivities == 0 && !activity.isChangingConfigurations) UnlockSession.lock()
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

    override fun onActivityResumed(activity: Activity) = Unit

    override fun onActivityPaused(activity: Activity) = Unit

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

    override fun onActivityDestroyed(activity: Activity) = Unit
}
