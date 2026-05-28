package ai.frankenai.nativeapp.memory

import ai.frankenai.nativeapp.cognition.MemoryProvider
import ai.frankenai.nativeapp.util.RuntimeLogger
import kotlinx.coroutines.*
import java.util.concurrent.ConcurrentLinkedQueue

class MemoryMirror {

    private val mirrorScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val mirrorQueue = ConcurrentLinkedQueue<MirrorTask>()
    private var isProcessing = false

    private val providers = mutableListOf<MemoryProvider>()

    data class MirrorTask(
        val action: String,
        val target: String,
        val content: String,
        val timestamp: Long = System.currentTimeMillis()
    )

    fun addProvider(provider: MemoryProvider) {
        if (provider.name != "builtin") {
            providers.add(provider)
            RuntimeLogger.i(TAG, "Memory mirror provider registered: ${provider.name}")
        }
    }

    fun mirrorMemory(action: String, target: String, content: String) {
        if (providers.isEmpty()) {
            RuntimeLogger.d(TAG, "No external providers registered, skipping mirror")
            return
        }

        val task = MirrorTask(action, target, content)
        mirrorQueue.add(task)
        RuntimeLogger.d(TAG, "Memory mirror task queued: $action -> $target (${content.length} chars)")

        if (!isProcessing) {
            processMirrorQueue()
        }
    }

    fun mirrorSession(sessionId: String, messages: List<Map<String, String>>) {
        if (providers.isEmpty()) {
            return
        }

        mirrorScope.launch {
            for (provider in providers) {
                try {
                    provider.onSessionEnd(messages)
                    RuntimeLogger.d(TAG, "Session mirrored to provider: ${provider.name}")
                } catch (e: Exception) {
                    RuntimeLogger.w(TAG, "Failed to mirror session to ${provider.name}: ${e.message}")
                }
            }
        }
    }

    fun mirrorTurn(userContent: String, assistantContent: String, sessionId: String = "") {
        if (providers.isEmpty()) {
            return
        }

        mirrorScope.launch {
            for (provider in providers) {
                try {
                    provider.syncTurn(userContent, assistantContent, sessionId)
                } catch (e: Exception) {
                    RuntimeLogger.w(TAG, "Failed to mirror turn to ${provider.name}: ${e.message}")
                }
            }
        }
    }

    fun getMirrorStats(): MirrorStats {
        return MirrorStats(
            providerCount = providers.size,
            pendingTasks = mirrorQueue.size,
            providerNames = providers.map { it.name }
        )
    }

    fun shutdown() {
        mirrorScope.cancel()
        mirrorQueue.clear()
        isProcessing = false
    }

    private fun processMirrorQueue() {
        mirrorScope.launch {
            isProcessing = true

            try {
                while (mirrorQueue.isNotEmpty()) {
                    val task = mirrorQueue.poll() ?: break

                    for (provider in providers) {
                        try {
                            provider.onMemoryWrite(task.action, task.target, task.content)
                            RuntimeLogger.d(TAG, "Mirrored to ${provider.name}: ${task.action} -> ${task.target}")
                        } catch (e: Exception) {
                            RuntimeLogger.w(TAG, "Failed to mirror to ${provider.name}: ${e.message}")
                        }
                    }

                    delay(100)
                }
            } finally {
                isProcessing = false
            }
        }
    }

    data class MirrorStats(
        val providerCount: Int,
        val pendingTasks: Int,
        val providerNames: List<String>
    )

    companion object {
        private const val TAG = "MemoryMirror"
    }
}
