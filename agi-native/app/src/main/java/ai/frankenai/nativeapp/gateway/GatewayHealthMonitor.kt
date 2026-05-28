package ai.frankenai.nativeapp.gateway

import android.util.Log
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

class GatewayHealthMonitor {
    companion object {
        private const val TAG = "GatewayHealthMonitor"
        private const val CHECK_INTERVAL_MS = 30000L
    }

    private val scheduler: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor()
    private var isRunning = false
    private var currentMemoryUsage: Long = 0

    fun startMonitoring() {
        if (isRunning) return
        isRunning = true

        scheduler.scheduleAtFixedRate({
            try {
                performHealthCheck()
            } catch (e: Exception) {
                Log.e(TAG, "Health check failed", e)
            }
        }, 0, CHECK_INTERVAL_MS, TimeUnit.MILLISECONDS)

        Log.i(TAG, "Health monitoring started")
    }

    fun stopMonitoring() {
        isRunning = false
        scheduler.shutdown()
        try {
            scheduler.awaitTermination(5, TimeUnit.SECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        Log.i(TAG, "Health monitoring stopped")
    }

    fun getCurrentMemoryUsage(): Long = currentMemoryUsage

    private fun performHealthCheck() {
        val runtime = Runtime.getRuntime()
        val usedMemory = runtime.totalMemory() - runtime.freeMemory()
        currentMemoryUsage = usedMemory

        val maxMemory = runtime.maxMemory()
        val usagePercent = (usedMemory.toDouble() / maxMemory.toDouble() * 100).toInt()

        if (usagePercent > 90) {
            Log.w(TAG, "High memory usage: $usagePercent%")
        }

        Log.d(TAG, "Memory usage: ${usedMemory / 1024 / 1024}MB / ${maxMemory / 1024 / 1024}MB ($usagePercent%)")
    }
}
