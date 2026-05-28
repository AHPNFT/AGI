package ai.frankenai.desktop.platform

import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.TrayState
import ai.frankenai.desktop.util.RuntimeLogger
import java.awt.Desktop
import java.awt.SystemTray
import java.awt.Toolkit
import java.awt.TrayIcon
import java.io.File
import java.net.URI

object DesktopPlatform {
    fun openUrl(url: String) {
        try {
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().browse(URI(url))
            }
        } catch (e: Exception) {
            RuntimeLogger.e("Platform", "Failed to open URL: ${e.message}")
        }
    }

    fun openFile(file: File) {
        try {
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().open(file)
            }
        } catch (e: Exception) {
            RuntimeLogger.e("Platform", "Failed to open file: ${e.message}")
        }
    }

    fun isSystemTraySupported(): Boolean = SystemTray.isSupported()

    fun getOsName(): String = System.getProperty("os.name") ?: "Unknown"

    fun isWindows(): Boolean = getOsName().lowercase().contains("windows")
    fun isMac(): Boolean = getOsName().lowercase().contains("mac")
    fun isLinux(): Boolean = getOsName().lowercase().contains("linux")
}
