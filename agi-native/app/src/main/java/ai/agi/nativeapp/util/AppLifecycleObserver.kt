package ai.agi.nativeapp.util

import android.app.Activity
import android.app.Application
import android.os.Bundle
import kotlinx.coroutines.runBlocking
import androidx.datastore.preferences.core.booleanPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import ai.agi.nativeapp.agiDataStore

class AppLifecycleObserver : Application.ActivityLifecycleCallbacks {
    
    private var activityReferences = 0
    private var isActivityChangingConfigurations = false
    
    @Volatile
    var isAppInForeground = true
        private set

    private fun isContinuousListenEnabled(): Boolean {
        return try {
            val app = ai.agi.nativeapp.AGIApplication.instance ?: return false
            runBlocking {
                app.agiDataStore.data.map { it[booleanPreferencesKey("continuous_listen_enabled")] ?: false }.first()
            }
        } catch (e: Exception) {
            false
        }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        activityReferences++
    }

    override fun onActivityStarted(activity: Activity) {
        if (!isAppInForeground && !isActivityChangingConfigurations) {
            isAppInForeground = true
            RuntimeLogger.i("AppLifecycle", "App entered foreground")
            ai.agi.nativeapp.overlay.FloatingBallService.hideFloatingView()
            if (ai.agi.nativeapp.voice.VoiceListeningService.isServiceRunning()) {
                ai.agi.nativeapp.voice.VoiceListeningService.pause()
                RuntimeLogger.i("AppLifecycle", "Voice listening paused (AGI in foreground, user can use mic button)")
            }
            ai.agi.nativeapp.voice.VoiceEngineManager.prepareSTT()
            RuntimeLogger.i("AppLifecycle", "STT preloaded for foreground")
        }
    }

    override fun onActivityResumed(activity: Activity) {}

    override fun onActivityPaused(activity: Activity) {}

    override fun onActivityStopped(activity: Activity) {
        activityReferences--
        if (activityReferences < 0) activityReferences = 0
        isActivityChangingConfigurations = activity.isChangingConfigurations
        RuntimeLogger.i("AppLifecycle", "onActivityStopped: refs=$activityReferences, changing=$isActivityChangingConfigurations, wasForeground=$isAppInForeground")
        if (isAppInForeground && activityReferences == 0 && !isActivityChangingConfigurations) {
            isAppInForeground = false
            RuntimeLogger.i("AppLifecycle", "App entered background")
            ai.agi.nativeapp.voice.VoiceEngineManager.unprepareSTT()
            RuntimeLogger.i("AppLifecycle", "STT unpreloaded for background")
            val listenEnabled = isContinuousListenEnabled()
            RuntimeLogger.i("AppLifecycle", "Continuous listen enabled: $listenEnabled, FloatingBallService.isRunning: ${ai.agi.nativeapp.overlay.FloatingBallService.isRunning}, instance: ${ai.agi.nativeapp.overlay.FloatingBallService.instance != null}")
            if (listenEnabled) {
                ai.agi.nativeapp.overlay.FloatingBallService.showFloatingView()
                RuntimeLogger.i("AppLifecycle", "showFloatingView called")
                val app = ai.agi.nativeapp.AGIApplication.instance
                if (app != null) {
                    if (ai.agi.nativeapp.voice.VoiceListeningService.isServiceRunning()) {
                        ai.agi.nativeapp.voice.VoiceListeningService.resume()
                        RuntimeLogger.i("AppLifecycle", "Voice listening resumed (app in background)")
                    } else {
                        ai.agi.nativeapp.voice.VoiceListeningService.start(app)
                        RuntimeLogger.i("AppLifecycle", "Voice listening started (app in background)")
                    }
                }
            }
        }
    }

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}

    override fun onActivityDestroyed(activity: Activity) {}
}
