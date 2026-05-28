package ai.frankenai.nativeapp.agent.permissions

import android.content.Context
import android.util.Log
import java.io.File
import java.io.DataOutputStream

object RootManager {

    private const val TAG = "RootManager"

    fun isDeviceRooted(): Boolean {
        return checkRootMethod1() || checkRootMethod2() || checkRootMethod3()
    }

    private fun checkRootMethod1(): Boolean {
        val paths = arrayOf(
            "/system/app/Superuser.apk",
            "/system/xbin/su",
            "/system/bin/su",
            "/sbin/su",
            "/data/local/xbin/su",
            "/data/local/bin/su",
            "/system/sd/xbin/su",
            "/system/bin/failsafe/su",
            "/data/local/su",
            "/su/bin/su",
            "/magisk/.core/bin/su",
            "/system/app/SuperSU",
            "/system/app/SuperSU.apk",
            "/system/etc/init.d/99SuperSUDaemon",
            "/dev/com.koushikdutta.superuser.daemon/",
            "/system/xbin/daemonsu"
        )
        return paths.any { File(it).exists() }
    }

    private fun checkRootMethod2(): Boolean {
        var process: Process? = null
        return try {
            process = Runtime.getRuntime().exec(arrayOf("which", "su"))
            val input = process.inputStream.bufferedReader().readLine()
            input != null && input.isNotEmpty()
        } catch (_: Exception) {
            false
        } finally {
            process?.destroy()
        }
    }

    private fun checkRootMethod3(): Boolean {
        return try {
            val process = Runtime.getRuntime().exec("su")
            val os = DataOutputStream(process.outputStream)
            os.writeBytes("exit\n")
            os.flush()
            val exitValue = process.waitFor()
            exitValue == 0
        } catch (_: Exception) {
            false
        }
    }

    fun requestRootAccess(): RootCheckResult {
        return try {
            val process = Runtime.getRuntime().exec("su")
            val os = DataOutputStream(process.outputStream)
            os.writeBytes("id\n")
            os.writeBytes("exit\n")
            os.flush()
            val exitValue = process.waitFor()
            if (exitValue == 0) {
                val input = process.inputStream.bufferedReader().readText()
                if (input.contains("uid=0")) {
                    Log.d(TAG, "Root access granted: $input")
                    RootCheckResult.Granted
                } else {
                    Log.w(TAG, "Root access denied or not root: $input")
                    RootCheckResult.Denied
                }
            } else {
                val error = process.errorStream.bufferedReader().readText()
                Log.w(TAG, "Root request failed (exit=$exitValue): $error")
                RootCheckResult.Denied
            }
        } catch (e: Exception) {
            Log.e(TAG, "Root request error: ${e.message}")
            RootCheckResult.NotAvailable
        }
    }

    fun executeWithRoot(command: String): CommandResult {
        return try {
            val process = Runtime.getRuntime().exec("su")
            val os = DataOutputStream(process.outputStream)
            os.writeBytes("$command\n")
            os.writeBytes("exit\n")
            os.flush()
            val exitValue = process.waitFor()
            val output = process.inputStream.bufferedReader().readText()
            val error = process.errorStream.bufferedReader().readText()
            CommandResult(
                success = exitValue == 0,
                output = output,
                error = error,
                exitCode = exitValue
            )
        } catch (e: Exception) {
            CommandResult(
                success = false,
                output = "",
                error = e.message ?: "Unknown error",
                exitCode = -1
            )
        }
    }

    fun grantPermissionWithRoot(permission: String): Boolean {
        val result = executeWithRoot("pm grant ai.frankenai.nativeapp $permission")
        return result.success
    }

    fun grantAllRuntimePermissionsWithRoot(): Pair<Int, Int> {
        val permissions = listOf(
            android.Manifest.permission.CAMERA,
            android.Manifest.permission.RECORD_AUDIO,
            android.Manifest.permission.ACCESS_FINE_LOCATION,
            android.Manifest.permission.READ_CONTACTS,
            android.Manifest.permission.WRITE_CONTACTS,
            android.Manifest.permission.CALL_PHONE,
            android.Manifest.permission.READ_CALL_LOG,
            android.Manifest.permission.SEND_SMS,
            android.Manifest.permission.READ_SMS,
            android.Manifest.permission.READ_CALENDAR,
            android.Manifest.permission.WRITE_CALENDAR,
            android.Manifest.permission.BLUETOOTH_CONNECT,
            android.Manifest.permission.ACTIVITY_RECOGNITION
        )

        val sdkPermissions = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            permissions + android.Manifest.permission.READ_MEDIA_IMAGES +
                    android.Manifest.permission.POST_NOTIFICATIONS
        } else {
            permissions + android.Manifest.permission.READ_EXTERNAL_STORAGE +
                    android.Manifest.permission.WRITE_EXTERNAL_STORAGE
        }

        var granted = 0
        var failed = 0
        for (perm in sdkPermissions) {
            val result = executeWithRoot("pm grant ai.frankenai.nativeapp $perm")
            if (result.success) granted++ else failed++
        }
        return Pair(granted, failed)
    }
}

sealed class RootCheckResult {
    data object Granted : RootCheckResult()
    data object Denied : RootCheckResult()
    data object NotAvailable : RootCheckResult()
}

data class CommandResult(
    val success: Boolean,
    val output: String,
    val error: String,
    val exitCode: Int
)
