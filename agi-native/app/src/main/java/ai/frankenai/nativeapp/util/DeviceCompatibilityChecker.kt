package ai.frankenai.nativeapp.util

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Environment
import java.io.File

data class DeviceCompatibilityResult(
    val hasWarnings: Boolean,
    val warnings: List<String>
)

object DeviceCompatibilityChecker {

    fun checkCompatibility(context: Context, requiredRamMB: Int): DeviceCompatibilityResult {
        val warnings = mutableListOf<String>()

        val availableRamMB = getAvailableRamMB(context)
        if (availableRamMB < requiredRamMB) {
            warnings.add("模型较大（需�?${requiredRamMB}MB，当前可�?${availableRamMB}MB），可能导致系统卡顿或崩�?)
        }

        val apiLevel = Build.VERSION.SDK_INT
        if (apiLevel < 26) {
            warnings.add("Android 版本过低（需�?Android 8.0+，当�?Android ${Build.VERSION.RELEASE}），可能无法正常运行")
        }

        val storageAvailable = getAvailableStorageMB()
        if (storageAvailable < requiredRamMB * 1.5) {
            warnings.add("存储空间不足，建议至�?${requiredRamMB * 1.5 / 1024}GB 可用空间")
        }

        return DeviceCompatibilityResult(
            hasWarnings = warnings.isNotEmpty(),
            warnings = warnings
        )
    }

    private fun getAvailableRamMB(context: Context): Int {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memoryInfo)
        return (memoryInfo.availMem / (1024 * 1024)).toInt()
    }

    private fun getAvailableStorageMB(): Int {
        val stat = android.os.StatFs(Environment.getDataDirectory().path)
        val availableBytes = stat.availableBytes
        return (availableBytes / (1024 * 1024)).toInt()
    }
}
