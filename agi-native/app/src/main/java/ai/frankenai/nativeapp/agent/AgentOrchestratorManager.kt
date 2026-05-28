package ai.frankenai.nativeapp.agent

import android.content.Context
import ai.frankenai.nativeapp.util.RuntimeLogger

object AgentOrchestratorManager {
    private const val TAG = "AgentOrchestratorManager"
    private var instance: AgentOrchestrator? = null
    private var isShuttingDown = false

    fun initialize(context: Context) {
        if (isShuttingDown) {
            RuntimeLogger.w(TAG, "Ignoring initialize during shutdown")
            return
        }
        if (instance != null) {
            RuntimeLogger.i(TAG, "AgentOrchestrator already initialized, skipping")
            return
        }
        instance = AgentOrchestrator(context)
        RuntimeLogger.i(TAG, "AgentOrchestrator instance created")
    }

    fun getInstance(): AgentOrchestrator? {
        return instance
    }

    fun shutdown() {
        if (instance == null) return
        isShuttingDown = true
        try {
            instance?.clearHistory()
        } catch (_: Exception) {}
        instance = null
        isShuttingDown = false
        RuntimeLogger.i(TAG, "AgentOrchestrator shutdown complete")
    }
}
