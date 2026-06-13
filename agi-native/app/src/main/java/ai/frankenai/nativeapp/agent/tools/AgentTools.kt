package ai.frankenai.nativeapp.agent.tools

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Settings
import android.widget.Toast
import ai.frankenai.nativeapp.agent.accessibility.FrankenAIAccessibilityService

sealed class ToolResult {
    data class Success(val message: String) : ToolResult()
    data class Error(val message: String) : ToolResult()
}

object AgentTools {

    fun callPhone(context: Context, phoneNumber: String): ToolResult {
        return try {
            val intent = Intent(Intent.ACTION_CALL).apply {
                data = Uri.parse("tel:$phoneNumber")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ToolResult.Success("Calling $phoneNumber")
        } catch (e: Exception) {
            ToolResult.Error("Failed to call: ${e.message}")
        }
    }

    fun dialPhone(context: Context, phoneNumber: String): ToolResult {
        return try {
            val intent = Intent(Intent.ACTION_DIAL).apply {
                data = Uri.parse("tel:$phoneNumber")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ToolResult.Success("Dialing $phoneNumber")
        } catch (e: Exception) {
            ToolResult.Error("Failed to dial: ${e.message}")
        }
    }

    fun sendSms(context: Context, phoneNumber: String, message: String): ToolResult {
        return try {
            val intent = Intent(Intent.ACTION_SENDTO).apply {
                data = Uri.parse("smsto:$phoneNumber")
                putExtra("sms_body", message)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ToolResult.Success("SMS composer opened for $phoneNumber")
        } catch (e: Exception) {
            ToolResult.Error("Failed to send SMS: ${e.message}")
        }
    }

    fun openApp(context: Context, packageName: String): ToolResult {
        return try {
            val pm = context.packageManager
            val launchIntent = pm.getLaunchIntentForPackage(packageName)
            if (launchIntent != null) {
                launchIntent.addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                )
                val componentName = launchIntent.resolveActivity(pm)
                if (componentName != null) {
                    launchIntent.component = componentName
                }
                context.startActivity(launchIntent)
                Thread.sleep(2000)
                ToolResult.Success("Opened $packageName")
            } else {
                val intent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                    setPackage(packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                }
                val resolveInfo = pm.resolveActivity(intent, 0)
                if (resolveInfo != null) {
                    intent.component = android.content.ComponentName(
                        resolveInfo.activityInfo.packageName,
                        resolveInfo.activityInfo.name
                    )
                    context.startActivity(intent)
                    Thread.sleep(2000)
                    ToolResult.Success("Opened $packageName")
                } else {
                    ToolResult.Error("App '$packageName' is not installed or cannot be launched. Use list_installed_apps to find apps.")
                }
            }
        } catch (e: Exception) {
            ToolResult.Error("Failed to open app: ${e.message}")
        }
    }

    fun openUrl(context: Context, url: String): ToolResult {
        return try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                data = Uri.parse(if (url.startsWith("http")) url else "https://$url")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ToolResult.Success("Opened $url")
        } catch (e: Exception) {
            ToolResult.Error("Failed to open URL: ${e.message}")
        }
    }

    fun setVolume(context: Context, streamType: Int, volume: Int): ToolResult {
        return try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val max = am.getStreamMaxVolume(streamType)
            val clamped = volume.coerceIn(0, max)
            am.setStreamVolume(streamType, clamped, AudioManager.FLAG_SHOW_UI)
            ToolResult.Success("Volume set to $clamped (max: $max)")
        } catch (e: Exception) {
            ToolResult.Error("Failed to set volume: ${e.message}")
        }
    }

    fun getVolume(context: Context, streamType: Int): ToolResult {
        return try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val current = am.getStreamVolume(streamType)
            val max = am.getStreamMaxVolume(streamType)
            ToolResult.Success("Volume: $current / $max")
        } catch (e: Exception) {
            ToolResult.Error("Failed to get volume: ${e.message}")
        }
    }

    fun setBrightness(context: Context, brightness: Int): ToolResult {
        return try {
            val clamped = brightness.coerceIn(0, 255)
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS,
                clamped
            )
            ToolResult.Success("Brightness set to $clamped")
        } catch (e: Exception) {
            ToolResult.Error("Failed to set brightness: ${e.message}")
        }
    }

    fun toggleWifi(context: Context): ToolResult {
        return try {
            val intent = Intent(Settings.ACTION_WIFI_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ToolResult.Success("Opened WiFi settings")
        } catch (e: Exception) {
            ToolResult.Error("Failed to open WiFi settings: ${e.message}")
        }
    }

    fun toggleBluetooth(context: Context): ToolResult {
        return try {
            val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ToolResult.Success("Opened Bluetooth settings")
        } catch (e: Exception) {
            ToolResult.Error("Failed to open Bluetooth settings: ${e.message}")
        }
    }

    fun openSettings(context: Context, setting: String): ToolResult {
        return try {
            val intent = when (setting.lowercase()) {
                "wifi" -> Intent(Settings.ACTION_WIFI_SETTINGS)
                "bluetooth" -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                "location" -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
                "battery" -> Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
                "display" -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
                "sound" -> Intent(Settings.ACTION_SOUND_SETTINGS)
                "storage" -> Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
                "about" -> Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)
                "accessibility" -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                "apps" -> Intent(Settings.ACTION_APPLICATION_SETTINGS)
                "notifications" -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                }
                else -> Intent(Settings.ACTION_SETTINGS)
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            ToolResult.Success("Opened $setting settings")
        } catch (e: Exception) {
            ToolResult.Error("Failed to open settings: ${e.message}")
        }
    }

    fun createContact(context: Context, name: String, phone: String, email: String = ""): ToolResult {
        return try {
            val intent = Intent(Intent.ACTION_INSERT).apply {
                type = ContactsContract.Contacts.CONTENT_TYPE
                putExtra(ContactsContract.Intents.Insert.NAME, name)
                putExtra(ContactsContract.Intents.Insert.PHONE, phone)
                if (email.isNotEmpty()) {
                    putExtra(ContactsContract.Intents.Insert.EMAIL, email)
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ToolResult.Success("Contact creation opened for $name")
        } catch (e: Exception) {
            ToolResult.Error("Failed to create contact: ${e.message}")
        }
    }

    fun shareText(context: Context, text: String): ToolResult {
        return try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Share").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            ToolResult.Success("Share dialog opened")
        } catch (e: Exception) {
            ToolResult.Error("Failed to share: ${e.message}")
        }
    }

    fun screenClick(x: Float, y: Float): ToolResult {
        val service = FrankenAIAccessibilityService.instance
            ?: return ToolResult.Error("Accessibility service not enabled")
        val result = service.performClick(x, y)
        return if (result) ToolResult.Success("Clicked at ($x, $y)")
        else ToolResult.Error("Click failed")
    }

    fun screenSwipe(startX: Float, startY: Float, endX: Float, endY: Float, duration: Long = 300): ToolResult {
        val service = FrankenAIAccessibilityService.instance
            ?: return ToolResult.Error("Accessibility service not enabled")
        val result = service.performSwipe(startX, startY, endX, endY, duration)
        return if (result) ToolResult.Success("Swiped from ($startX, $startY) to ($endX, $endY)")
        else ToolResult.Error("Swipe failed")
    }

    fun screenLongClick(x: Float, y: Float): ToolResult {
        val service = FrankenAIAccessibilityService.instance
            ?: return ToolResult.Error("Accessibility service not enabled")
        val result = service.performLongClick(x, y)
        return if (result) ToolResult.Success("Long clicked at ($x, $y)")
        else ToolResult.Error("Long click failed")
    }

    fun clickOnText(text: String): ToolResult {
        val service = FrankenAIAccessibilityService.instance
            ?: return ToolResult.Error("Accessibility service not enabled")
        val result = service.clickOnText(text)
        return if (result) ToolResult.Success("Clicked on text: $text")
        else ToolResult.Error("Could not find or click text: $text")
    }

    fun getScreenInfo(): ToolResult {
        val service = FrankenAIAccessibilityService.instance
            ?: return ToolResult.Error("Accessibility service not enabled")
        val state = service.screenState.value
            ?: return ToolResult.Error("No screen state available")
        val summary = buildString {
            appendLine("Package: ${state.packageName}")
            appendLine("Activity: ${state.className}")
            appendLine("Elements: ${state.elements.size}")
            appendLine("---")
            state.elements.take(30).forEach { el ->
                if (el.text.isNotEmpty() || el.contentDescription.isNotEmpty()) {
                    val label = el.text.ifEmpty { el.contentDescription }
                    appendLine("[${el.className.substringAfterLast(".")}] \"$label\" at (${el.bounds.centerX},${el.bounds.centerY}) clickable=${el.isClickable}")
                }
            }
        }
        return ToolResult.Success(summary)
    }

    fun goHome(context: Context): ToolResult {
        return try {
            val intent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ToolResult.Success("Went to home screen")
        } catch (e: Exception) {
            ToolResult.Error("Failed to go home: ${e.message}")
        }
    }

    fun goBack(): ToolResult {
        val service = FrankenAIAccessibilityService.instance
            ?: return ToolResult.Error("Accessibility service not enabled")
        return try {
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            ToolResult.Success("Pressed back")
        } catch (e: Exception) {
            ToolResult.Error("Failed to press back: ${e.message}")
        }
    }

    fun openRecentApps(): ToolResult {
        val service = FrankenAIAccessibilityService.instance
            ?: return ToolResult.Error("Accessibility service not enabled")
        return try {
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
            ToolResult.Success("Opened recent apps")
        } catch (e: Exception) {
            ToolResult.Error("Failed to open recent apps: ${e.message}")
        }
    }

    fun openNotifications(): ToolResult {
        val service = FrankenAIAccessibilityService.instance
            ?: return ToolResult.Error("Accessibility service not enabled")
        return try {
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)
            ToolResult.Success("Opened notifications")
        } catch (e: Exception) {
            ToolResult.Error("Failed to open notifications: ${e.message}")
        }
    }

    fun openQuickSettings(): ToolResult {
        val service = FrankenAIAccessibilityService.instance
            ?: return ToolResult.Error("Accessibility service not enabled")
        return try {
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
            ToolResult.Success("Opened quick settings")
        } catch (e: Exception) {
            ToolResult.Error("Failed to open quick settings: ${e.message}")
        }
    }

    fun showToast(context: Context, message: String): ToolResult {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        return ToolResult.Success("Toast shown")
    }

    fun listInstalledApps(context: Context, filter: String = ""): ToolResult {
        return try {
            val pm = context.packageManager
            val apps = pm.getInstalledApplications(0)
                .filter { it.packageName != context.packageName }
                .filter { appInfo ->
                    if (filter.isEmpty()) true
                    else appInfo.packageName.contains(filter, ignoreCase = true) ||
                        (appInfo.loadLabel(pm).toString().contains(filter, ignoreCase = true))
                }
                .sortedBy { it.loadLabel(pm).toString().lowercase() }

            if (apps.isEmpty()) {
                return ToolResult.Success("No apps found${if (filter.isNotEmpty()) " matching '$filter'" else ""}")
            }

            val sb = StringBuilder()
            sb.appendLine("Installed apps (${apps.size}):")
            apps.take(100).forEach { appInfo ->
                val label = appInfo.loadLabel(pm).toString()
                val isSystem = (appInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
                val type = if (isSystem) "[System]" else "[User]"
                sb.appendLine("$type $label - ${appInfo.packageName}")
            }
            if (apps.size > 100) {
                sb.appendLine("... and ${apps.size - 100} more apps. Use filter to narrow results.")
            }
            ToolResult.Success(sb.toString())
        } catch (e: Exception) {
            ToolResult.Error("Failed to list apps: ${e.message}")
        }
    }

    fun searchContacts(context: Context, query: String): ToolResult {
        return try {
            val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.TYPE
            )
            val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
            val selectionArgs = arrayOf("%$query%")

            val cursor = context.contentResolver.query(uri, projection, selection, selectionArgs, "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC")

            if (cursor == null) {
                return ToolResult.Error("Failed to query contacts. Permission may not be granted.")
            }

            val contacts = mutableListOf<String>()
            cursor.use {
                val nameIndex = it.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numberIndex = it.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (it.moveToNext()) {
                    val name = it.getString(nameIndex)
                    val number = it.getString(numberIndex)
                    contacts.add("$name: $number")
                }
            }

            if (contacts.isEmpty()) {
                ToolResult.Success("No contacts found matching '$query'")
            } else {
                ToolResult.Success("Found ${contacts.size} contact(s):\n${contacts.joinToString("\n")}")
            }
        } catch (e: SecurityException) {
            ToolResult.Error("Contacts permission not granted. Please grant READ_CONTACTS permission.")
        } catch (e: Exception) {
            ToolResult.Error("Failed to search contacts: ${e.message}")
        }
    }

    fun openAppByName(context: Context, appName: String): ToolResult {
        return try {
            val pm = context.packageManager
            val apps = pm.getInstalledApplications(0)
                .filter { it.packageName != context.packageName }
                .filter { appInfo ->
                    appInfo.packageName.contains(appName, ignoreCase = true) ||
                        appInfo.loadLabel(pm).toString().contains(appName, ignoreCase = true)
                }

            if (apps.isEmpty()) {
                return ToolResult.Error("No app found matching '$appName'. Use list_installed_apps to see all apps.")
            }

            val targetApp = apps.firstOrNull { appInfo ->
                (appInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) == 0
            } ?: apps.first()

            val launchIntent = pm.getLaunchIntentForPackage(targetApp.packageName)
            if (launchIntent != null) {
                launchIntent.addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                )
                val componentName = launchIntent.resolveActivity(pm)
                if (componentName != null) {
                    launchIntent.component = componentName
                }
                context.startActivity(launchIntent)
                Thread.sleep(2000)
                ToolResult.Success("Opened ${targetApp.loadLabel(pm)} (${targetApp.packageName})")
            } else {
                val intent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                    setPackage(targetApp.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                }
                val resolveInfo = pm.resolveActivity(intent, 0)
                if (resolveInfo != null) {
                    intent.component = android.content.ComponentName(
                        resolveInfo.activityInfo.packageName,
                        resolveInfo.activityInfo.name
                    )
                    context.startActivity(intent)
                    Thread.sleep(2000)
                    ToolResult.Success("Opened ${targetApp.loadLabel(pm)} (${targetApp.packageName})")
                } else {
                    ToolResult.Error("Found ${targetApp.packageName} but cannot launch it")
                }
            }
        } catch (e: Exception) {
            ToolResult.Error("Failed to open app by name: ${e.message}")
        }
    }

    fun switchInputMethod(imeId: String): ToolResult {
        return ai.frankenai.nativeapp.agent.shell.ShellExecutor.execute("ime set $imeId", 5).let { r ->
            when (r) {
                is ToolResult.Success -> ToolResult.Success("Switched to input method: $imeId")
                is ToolResult.Error -> ToolResult.Error("Failed to switch input method: ${r.message}")
            }
        }
    }

    fun listInputMethods(): ToolResult {
        return ai.frankenai.nativeapp.agent.shell.ShellExecutor.execute("ime list -a", 5).let { r ->
            when (r) {
                is ToolResult.Success -> ToolResult.Success("Available input methods:\n${r.message}")
                is ToolResult.Error -> ToolResult.Error("Failed to list input methods: ${r.message}")
            }
        }
    }

    fun getCurrentInputMethod(): ToolResult {
        return ai.frankenai.nativeapp.agent.shell.ShellExecutor.execute("settings get secure default_input_method", 5).let { r ->
            when (r) {
                is ToolResult.Success -> {
                    val ime = r.message.trim()
                    if (ime.isNotBlank() && !ime.startsWith("Exit") && !ime.contains("error", ignoreCase = true)) {
                        ToolResult.Success("Current input method: $ime")
                    } else {
                        ToolResult.Error("Could not determine current input method: $ime")
                    }
                }
                is ToolResult.Error -> ToolResult.Error("Failed to get current input method: ${r.message}")
            }
        }
    }
}
