package ai.frankenai.nativeapp.agent.shell

import android.content.Context
import ai.frankenai.nativeapp.agiDataStore
import ai.frankenai.nativeapp.agent.tools.ToolResult
import ai.frankenai.nativeapp.util.RuntimeLogger
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

object AdbManager {

    private const val TAG = "AdbManager"

    private var adbPath: String = ""
    private var connectedDevice: String = ""
    private var isConnected = false

    private val ADB_PATH_KEY = stringPreferencesKey("adb_binary_path")
    private val ADB_DEVICE_KEY = stringPreferencesKey("adb_device_address")

    suspend fun init(context: Context) {
        val prefs = context.agiDataStore.data.first()
        adbPath = prefs[ADB_PATH_KEY] ?: ""
        val savedDevice = prefs[ADB_DEVICE_KEY] ?: ""
        if (adbPath.isNotEmpty() && savedDevice.isNotEmpty()) {
            RuntimeLogger.i(TAG, "Loaded ADB config: path=$adbPath, device=$savedDevice")
        }
    }

    suspend fun saveConfig(context: Context, path: String, device: String) {
        adbPath = path
        context.agiDataStore.edit { prefs ->
            prefs[ADB_PATH_KEY] = path
            prefs[ADB_DEVICE_KEY] = device
        }
        RuntimeLogger.i(TAG, "Saved ADB config: path=$path, device=$device")
    }

    suspend fun getSavedPath(context: Context): String {
        return context.agiDataStore.data.first()[ADB_PATH_KEY] ?: ""
    }

    suspend fun getSavedDevice(context: Context): String {
        return context.agiDataStore.data.first()[ADB_DEVICE_KEY] ?: ""
    }

    fun connect(deviceAddress: String): ToolResult {
        if (adbPath.isEmpty()) {
            return ToolResult.Error("ADB path not configured. Please set ADB binary path in Settings.")
        }

        RuntimeLogger.i(TAG, "Connecting to $deviceAddress via ADB")
        val result = ShellExecutor.executeAdb(adbPath, "connect $deviceAddress", 10)

        return if (result is ToolResult.Success) {
            val output = result.message
            if (output.contains("connected", ignoreCase = true) || output.contains("already connected", ignoreCase = true)) {
                connectedDevice = deviceAddress
                isConnected = true
                RuntimeLogger.i(TAG, "ADB connected to $deviceAddress")
                ToolResult.Success("Connected to $deviceAddress")
            } else {
                isConnected = false
                RuntimeLogger.w(TAG, "ADB connect failed: $output")
                ToolResult.Error("Connection failed: $output")
            }
        } else {
            isConnected = false
            result
        }
    }

    fun pair(deviceAddress: String, pairingCode: String): ToolResult {
        if (adbPath.isEmpty()) {
            return ToolResult.Error("ADB path not configured. Please set ADB binary path in Settings.")
        }

        RuntimeLogger.i(TAG, "Pairing with $deviceAddress using code $pairingCode")
        val result = ShellExecutor.executeAdb(adbPath, "pair $deviceAddress $pairingCode", 15)

        return if (result is ToolResult.Success) {
            val output = result.message
            if (output.contains("successfully", ignoreCase = true) || output.contains("paired", ignoreCase = true)) {
                RuntimeLogger.i(TAG, "ADB paired with $deviceAddress")
                ToolResult.Success("Paired with $deviceAddress")
            } else {
                RuntimeLogger.w(TAG, "ADB pair result: $output")
                ToolResult.Success("Pair response: $output")
            }
        } else {
            RuntimeLogger.w(TAG, "ADB pair failed: ${(result as ToolResult.Error).message}")
            result
        }
    }

    fun disconnect(): ToolResult {
        if (!isConnected) return ToolResult.Success("Not connected")

        val result = ShellExecutor.executeAdb(adbPath, "disconnect $connectedDevice", 5)
        isConnected = false
        connectedDevice = ""
        return result
    }

    fun executeAdbCommand(adbCommand: String, timeoutSeconds: Long = 10): ToolResult {
        if (adbPath.isEmpty()) {
            return ToolResult.Error("ADB not configured")
        }

        if (!isConnected && connectedDevice.isEmpty()) {
            return ToolResult.Error("ADB not connected. Use adb_connect first.")
        }

        val targetDevice = if (connectedDevice.isNotEmpty()) "-s $connectedDevice " else ""
        val fullCommand = "${targetDevice}${adbCommand}"
        return ShellExecutor.executeAdb(adbPath, fullCommand, timeoutSeconds)
    }

    fun executeAdbShell(shellCommand: String, timeoutSeconds: Long = 10): ToolResult {
        if (adbPath.isNotEmpty() && (isConnected || connectedDevice.isNotEmpty())) {
            return executeAdbCommand("shell $shellCommand", timeoutSeconds)
        }
        RuntimeLogger.i(TAG, "ADB not connected, using local shell for: $shellCommand")
        return ShellExecutor.execute(shellCommand, timeoutSeconds)
    }

    fun isAdbAvailable(): Boolean = adbPath.isNotEmpty()

    fun isConnectedToAdb(): Boolean = isConnected

    fun getConnectedDevice(): String = connectedDevice

    fun listDevices(): ToolResult {
        if (adbPath.isEmpty()) return ToolResult.Error("ADB not configured")
        return ShellExecutor.executeAdb(adbPath, "devices", 5)
    }

    fun inputKeyevent(keycode: Int): ToolResult {
        return executeAdbShell("input keyevent $keycode")
    }

    fun inputTap(x: Int, y: Int): ToolResult {
        return executeAdbShell("input tap $x $y")
    }

    fun inputSwipe(x1: Int, y1: Int, x2: Int, y2: Int, duration: Int = 300): ToolResult {
        return executeAdbShell("input swipe $x1 $y1 $x2 $y2 $duration")
    }

    fun inputText(text: String): ToolResult {
        val hasChinese = text.any { it.code > 0x7F }
        if (hasChinese) {
            val broadcastResult = executeAdbShell("am broadcast -a com.android.adbkeyboard.INPUT --es text '$text'")
            if (broadcastResult is ToolResult.Success) {
                return broadcastResult
            }
            RuntimeLogger.i(TAG, "AdbKeyboard broadcast failed, trying clipboard fallback")
            return inputViaClipboard(text)
        }
        val escaped = text.replace(" ", "%s").replace("&", "\\&").replace("<", "\\<").replace(">", "\\>")
        return executeAdbShell("input text $escaped")
    }

    private fun inputViaClipboard(text: String): ToolResult {
        val setResult = executeAdbShell("am broadcast -a android.intent.action.CLIPBOARD_SET --es text '$text'")
        if (setResult is ToolResult.Error) {
            return inputViaLocalClipboard(text)
        }
        Thread.sleep(200)
        return executeAdbShell("input keyevent 279")
    }

    private fun inputViaLocalClipboard(text: String): ToolResult {
        return try {
            val context = ai.frankenai.nativeapp.FrankenAIApplication.instance ?: return ToolResult.Error("No application context")
            val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                ?: return ToolResult.Error("Clipboard service unavailable")
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("text", text))
            }
            Thread.sleep(300)
            executeAdbShell("input keyevent 279")
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Local clipboard input failed: ${e.message}")
            ToolResult.Error("Failed to input text: ${e.message}")
        }
    }

    fun screencap(outputPath: String): ToolResult {
        return executeAdbShell("screencap -p $outputPath")
    }

    fun dumpUi(outputPath: String): ToolResult {
        return executeAdbShell("uiautomator dump $outputPath")
    }

    fun getProp(propName: String): ToolResult {
        return executeAdbShell("getprop $propName")
    }

    fun installApk(apkPath: String): ToolResult {
        return executeAdbCommand("install -r $apkPath", 60)
    }

    fun uninstallApp(packageName: String): ToolResult {
        return executeAdbShell("pm uninstall $packageName")
    }

    fun grantPermission(packageName: String, permission: String): ToolResult {
        return executeAdbShell("pm grant $packageName $permission")
    }
}
