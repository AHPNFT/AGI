package ai.frankenai.nativeapp.agent.permissions

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import ai.frankenai.nativeapp.agent.accessibility.FrankenAIAccessibilityService
import kotlinx.coroutines.delay

enum class PermissionType(val key: String) {
    ACCESSIBILITY("accessibility"),
    OVERLAY("overlay"),
    BATTERY_OPTIMIZATION("battery"),
    APP_LIST("app_list"),
    NOTIFICATION("notification"),
    LOCATION("location"),
    CAMERA("camera"),
    MICROPHONE("microphone"),
    CONTACTS("contacts"),
    PHONE("phone"),
    SMS("sms"),
    STORAGE("storage")
}

data class PermissionState(
    val type: PermissionType,
    val isGranted: Boolean,
    val canAutoGrant: Boolean
)

object PermissionManager {

    private const val TAG = "PermissionManager"
    private val handler = Handler(Looper.getMainLooper())

    fun checkPermission(context: Context, type: PermissionType): Boolean {
        return when (type) {
            PermissionType.ACCESSIBILITY -> FrankenAIAccessibilityService.instance != null
            PermissionType.OVERLAY -> Settings.canDrawOverlays(context)
            PermissionType.BATTERY_OPTIMIZATION -> {
                val pm = context.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
                pm.isIgnoringBatteryOptimizations(context.packageName)
            }
            PermissionType.APP_LIST -> {
                try {
                    val apps = context.packageManager.getInstalledApplications(0)
                    apps.size > 0
                } catch (_: Exception) { false }
            }
            PermissionType.NOTIFICATION -> true
            PermissionType.LOCATION -> checkRuntimePermission(context, android.Manifest.permission.ACCESS_FINE_LOCATION)
            PermissionType.CAMERA -> checkRuntimePermission(context, android.Manifest.permission.CAMERA)
            PermissionType.MICROPHONE -> checkRuntimePermission(context, android.Manifest.permission.RECORD_AUDIO)
            PermissionType.CONTACTS -> checkRuntimePermission(context, android.Manifest.permission.READ_CONTACTS)
            PermissionType.PHONE -> checkRuntimePermission(context, android.Manifest.permission.CALL_PHONE)
            PermissionType.SMS -> checkRuntimePermission(context, android.Manifest.permission.SEND_SMS)
            PermissionType.STORAGE -> checkStoragePermission(context)
        }
    }

    private fun checkRuntimePermission(context: Context, permission: String): Boolean {
        return context.checkSelfPermission(permission) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    private fun checkStoragePermission(context: Context): Boolean {
        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            android.os.Environment.isExternalStorageManager()
        } else if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            context.checkSelfPermission(android.Manifest.permission.READ_MEDIA_IMAGES) == android.content.pm.PackageManager.PERMISSION_GRANTED
        } else {
            context.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED
        }
    }

    fun getAllPermissionStates(context: Context): List<PermissionState> {
        return PermissionType.entries.map { type ->
            PermissionState(
                type = type,
                isGranted = checkPermission(context, type),
                canAutoGrant = canAutoGrantPermission(type)
            )
        }
    }

    private fun canAutoGrantPermission(type: PermissionType): Boolean {
        return when (type) {
            PermissionType.ACCESSIBILITY -> true
            PermissionType.OVERLAY -> true
            PermissionType.BATTERY_OPTIMIZATION -> true
            PermissionType.APP_LIST -> true
            else -> false
        }
    }

    suspend fun autoGrantPermission(context: Context, type: PermissionType): AutoGrantResult {
        if (checkPermission(context, type)) {
            return AutoGrantResult.AlreadyGranted
        }

        val service = FrankenAIAccessibilityService.instance
            ?: return AutoGrantResult.Failed("Accessibility service not enabled. Enable it first.")

        when (type) {
            PermissionType.ACCESSIBILITY -> return autoGrantAccessibility(context, service)
            PermissionType.OVERLAY -> return autoGrantOverlay(context, service)
            PermissionType.BATTERY_OPTIMIZATION -> return autoGrantBattery(context, service)
            PermissionType.APP_LIST -> return autoGrantAppList(context, service)
            else -> return AutoGrantResult.Failed("Cannot auto-grant ${type.key}")
        }
    }

    private suspend fun autoGrantAccessibility(
        context: Context,
        service: FrankenAIAccessibilityService
    ): AutoGrantResult {
        try {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            delay(2000)

            val packageName = context.packageName
            val appName = context.applicationInfo.loadLabel(context.packageManager).toString()

            val keywords = listOf(appName, "frankenAI", "frankenAI", packageName)
            var found = false
            for (keyword in keywords) {
                val clicked = clickOnTextWithRetry(service, keyword, maxRetries = 3)
                if (clicked) {
                    found = true
                    break
                }
            }

            if (!found) {
                return AutoGrantResult.NeedManualAction("Opened accessibility settings. Please find and enable frankenAI manually.")
            }

            delay(1500)

            val toggleClicked = clickOnTextWithRetry(service, "开�?, maxRetries = 2)
                || clickOnTextWithRetry(service, "打开", maxRetries = 2)
                || clickOnTextWithRetry(service, "ON", maxRetries = 2)
                || clickOnTextWithRetry(service, "On", maxRetries = 2)
                || clickOnTextWithRetry(service, "Allow", maxRetries = 2)
                || clickOnTextWithRetry(service, "允许", maxRetries = 2)

            if (toggleClicked) {
                delay(1000)
                val confirmClicked = clickOnTextWithRetry(service, "确定", maxRetries = 2)
                    || clickOnTextWithRetry(service, "允许", maxRetries = 2)
                    || clickOnTextWithRetry(service, "OK", maxRetries = 2)
                    || clickOnTextWithRetry(service, "Allow", maxRetries = 2)
                delay(500)
            }

            delay(1000)
            return if (FrankenAIAccessibilityService.instance != null) {
                goHome(context, service)
                AutoGrantResult.Success
            } else {
                AutoGrantResult.NeedManualAction("Navigated to accessibility settings. Please complete the setup manually.")
            }
        } catch (e: Exception) {
            return AutoGrantResult.Failed("Error: ${e.message}")
        }
    }

    private suspend fun autoGrantOverlay(
        context: Context,
        service: FrankenAIAccessibilityService
    ): AutoGrantResult {
        try {
            context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            delay(2000)

            val toggleClicked = clickOnToggleWithRetry(service, maxRetries = 3)
            if (toggleClicked) {
                delay(1000)
                return if (Settings.canDrawOverlays(context)) {
                    goHome(context, service)
                    AutoGrantResult.Success
                } else {
                    AutoGrantResult.NeedManualAction("Navigated to overlay settings. Please enable the toggle manually.")
                }
            }

            val switchClicked = clickOnTextWithRetry(service, "允许", maxRetries = 2)
                || clickOnTextWithRetry(service, "Allow", maxRetries = 2)
                || clickOnTextWithRetry(service, "显示在其他应用上�?, maxRetries = 2)
                || clickOnTextWithRetry(service, "Display over other apps", maxRetries = 2)

            delay(1000)
            return if (Settings.canDrawOverlays(context)) {
                goHome(context, service)
                AutoGrantResult.Success
            } else {
                AutoGrantResult.NeedManualAction("Navigated to overlay settings. Please enable the toggle manually.")
            }
        } catch (e: Exception) {
            return AutoGrantResult.Failed("Error: ${e.message}")
        }
    }

    private suspend fun autoGrantBattery(
        context: Context,
        service: FrankenAIAccessibilityService
    ): AutoGrantResult {
        try {
            context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            delay(2000)

            val allowClicked = clickOnTextWithRetry(service, "允许", maxRetries = 3)
                || clickOnTextWithRetry(service, "Allow", maxRetries = 3)
                || clickOnTextWithRetry(service, "�?, maxRetries = 2)
                || clickOnTextWithRetry(service, "Yes", maxRetries = 2)
                || clickOnTextWithRetry(service, "忽略", maxRetries = 2)
                || clickOnTextWithRetry(service, "Don't optimize", maxRetries = 2)

            delay(1000)
            val pm = context.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
            return if (pm.isIgnoringBatteryOptimizations(context.packageName)) {
                goHome(context, service)
                AutoGrantResult.Success
            } else {
                AutoGrantResult.NeedManualAction("Navigated to battery settings. Please allow battery optimization exemption manually.")
            }
        } catch (e: Exception) {
            return AutoGrantResult.Failed("Error: ${e.message}")
        }
    }

    private suspend fun autoGrantAppList(
        context: Context,
        service: FrankenAIAccessibilityService
    ): AutoGrantResult {
        try {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            delay(2000)

            val clicked = clickOnTextWithRetry(service, "权限", maxRetries = 3)
                || clickOnTextWithRetry(service, "Permissions", maxRetries = 3)

            if (clicked) {
                delay(1500)
                val appListClicked = clickOnTextWithRetry(service, "应用列表", maxRetries = 2)
                    || clickOnTextWithRetry(service, "App list", maxRetries = 2)
                    || clickOnTextWithRetry(service, "查询全部软件�?, maxRetries = 2)

                if (appListClicked) {
                    delay(1000)
                    val allowClicked = clickOnTextWithRetry(service, "允许", maxRetries = 2)
                        || clickOnTextWithRetry(service, "Allow", maxRetries = 2)
                        || clickOnToggleWithRetry(service, maxRetries = 2)

                    delay(1000)
                }
            }

            return if (checkPermission(context, PermissionType.APP_LIST)) {
                goHome(context, service)
                AutoGrantResult.Success
            } else {
                AutoGrantResult.NeedManualAction("Navigated to app settings. Please grant app list permission manually.")
            }
        } catch (e: Exception) {
            return AutoGrantResult.Failed("Error: ${e.message}")
        }
    }

    private suspend fun clickOnTextWithRetry(
        service: FrankenAIAccessibilityService,
        text: String,
        maxRetries: Int = 3
    ): Boolean {
        repeat(maxRetries) { attempt ->
            val clicked = service.clickOnText(text)
            if (clicked) return true
            if (attempt < maxRetries - 1) {
                delay(800)
            }
        }
        return false
    }

    private suspend fun clickOnToggleWithRetry(
        service: FrankenAIAccessibilityService,
        maxRetries: Int = 3
    ): Boolean {
        val rootNode = service.rootInActiveWindow ?: return false
        try {
            val switchNode = findSwitchNode(rootNode)
            if (switchNode != null) {
                if (!switchNode.isChecked) {
                    val clickable = findClickableParent(service, switchNode)
                    clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    return true
                }
                switchNode.recycle()
                return false
            }
        } finally {
            rootNode.recycle()
        }

        repeat(maxRetries) { attempt ->
            val screenState = service.screenState.value
            if (screenState != null) {
                val toggle = screenState.elements.find {
                    it.isCheckable && it.className.contains("Switch", ignoreCase = true)
                }
                if (toggle != null) {
                    val x = toggle.bounds.centerX.toFloat()
                    val y = toggle.bounds.centerY.toFloat()
                    service.performClick(x, y)
                    return true
                }
            }
            if (attempt < maxRetries - 1) {
                delay(800)
            }
        }
        return false
    }

    private fun findSwitchNode(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isCheckable && node.className?.contains("Switch", ignoreCase = true) == true) {
            return AccessibilityNodeInfo.obtain(node)
        }
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { child ->
                val found = findSwitchNode(child)
                if (found != null) return found
                child.recycle()
            }
        }
        return null
    }

    private fun findClickableParent(service: FrankenAIAccessibilityService, node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current = AccessibilityNodeInfo.obtain(node)
        while (current != null) {
            if (current.isClickable) return current
            val parent = current.parent
            current.recycle()
            current = parent
        }
        return null
    }

    private fun goHome(context: Context, service: FrankenAIAccessibilityService) {
        context.startActivity(Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }

    suspend fun ensurePermission(context: Context, type: PermissionType): Boolean {
        if (checkPermission(context, type)) return true

        val result = autoGrantPermission(context, type)
        return when (result) {
            is AutoGrantResult.Success -> true
            is AutoGrantResult.AlreadyGranted -> true
            is AutoGrantResult.NeedManualAction -> false
            is AutoGrantResult.Failed -> false
        }
    }
}

sealed class AutoGrantResult {
    data object Success : AutoGrantResult()
    data object AlreadyGranted : AutoGrantResult()
    data class NeedManualAction(val message: String) : AutoGrantResult()
    data class Failed(val reason: String) : AutoGrantResult()
}
