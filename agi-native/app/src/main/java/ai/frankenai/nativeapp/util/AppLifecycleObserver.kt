package ai.frankenai.nativeapp.util

import android.app.Activity
import android.app.Application
import android.os.Bundle
import kotlinx.coroutines.runBlocking
import androidx.datastore.preferences.core.booleanPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import ai.frankenai.nativeapp.agiDataStore

class AppLifecycleObserver : Application.ActivityLifecycleCallbacks {
    
    private var activityReferences = 0
    private var isActivityChangingConfigurations = false
    
    @Volatile
    var isAppInForeground = true
        private set

    private fun isContinuousListenEnabled(): Boolean {
        return try {
            val app = ai.frankenai.nativeapp.FrankenAIApplication.instance ?: return false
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
            ai.frankenai.nativeapp.overlay.FloatingBallService.hideFloatingView()
            if (ai.frankenai.nativeapp.voice.VoiceListeningService.isServiceRunning()) {
                ai.frankenai.nativeapp.voice.VoiceListeningService.pause()
                RuntimeLogger.i("AppLifecycle", "Voice listening paused (frankenAI in foreground, user can use mic button)")
            }
            ai.frankenai.nativeapp.voice.VoiceEngineManager.prepareSTT()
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
            ai.frankenai.nativeapp.voice.VoiceEngineManager.unprepareSTT()
            RuntimeLogger.i("AppLifecycle", "STT unpreloaded for background")
            val listenEnabled = isContinuousListenEnabled()
            RuntimeLogger.i("AppLifecycle", "Continuous listen enabled: $listenEnabled, FloatingBallService.isRunning: ${ai.frankenai.nativeapp.overlay.FloatingBallService.isRunning}, instance: ${ai.frankenai.nativeapp.overlay.FloatingBallService.instance != null}")
            if (listenEnabled) {
                ai.frankenai.nativeapp.overlay.FloatingBallService.showFloatingView()
                RuntimeLogger.i("AppLifecycle", "showFloatingView called")
                val app = ai.frankenai.nativeapp.FrankenAIApplication.instance
                if (app != null) {
                    if (ai.frankenai.nativeapp.voice.VoiceListeningService.isServiceRunning()) {
                        ai.frankenai.nativeapp.voice.VoiceListeningService.resume()
                        RuntimeLogger.i("AppLifecycle", "Voice listening resumed (app in background)")
                    } else {
                        ai.frankenai.nativeapp.voice.VoiceListeningService.start(app)
                        RuntimeLogger.i("AppLifecycle", "Voice listening started (app in background)")
                    }
                }
            }
        }
    }

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}

    override fun onActivityDestroyed(activity: Activity) {}
}
