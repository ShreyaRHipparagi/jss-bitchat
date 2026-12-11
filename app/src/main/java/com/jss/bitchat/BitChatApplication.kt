package com.jss.bitchat

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.jss.bitchat.core.domain.repository.CampusMeshRepository
import com.jss.bitchat.service.MeshAlertNotifier
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class BitChatApplication : Application() {

    @Inject
    lateinit var campusMeshRepository: CampusMeshRepository

    @Inject
    lateinit var alertNotifier: MeshAlertNotifier

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var startedActivityCount = 0

    override fun onCreate() {
        super.onCreate()
        alertNotifier.ensureChannel()

        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                startedActivityCount++
            }

            override fun onActivityStopped(activity: Activity) {
                startedActivityCount = (startedActivityCount - 1).coerceAtLeast(0)
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })

        appScope.launch {
            campusMeshRepository.popupAlerts.collect { alert ->
                if (startedActivityCount == 0) {
                    alertNotifier.postIncomingAlert(alert)
                }
            }
        }
    }
}
