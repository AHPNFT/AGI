package ai.frankenai.desktop.agent.device

import ai.frankenai.desktop.util.RuntimeLogger
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.io.File
import java.net.URI
import java.util.concurrent.TimeUnit

object DeviceController {
    private const val TAG = "DeviceController"

    fun openBrowser(url: String): String {
        return try {
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().browse(URI(url))
                """{"success":true,"url":"$url"}"""
            } else {
                val os = System.getProperty("os.name").lowercase()
                val cmd = when {
                    os.contains("windows") -> "cmd /c start $url"
                    os.contains("mac") -> "open $url"
                    else -> "xdg-open $url"
                }
                Runtime.getRuntime().exec(cmd)
                """{"success":true,"url":"$url"}"""
            }
        } catch (e: Exception) {
            """{"error":"${e.message}"}"""
        }
    }

    fun executeShell(command: String, timeoutSeconds: Int = 30): String {
        return try {
            val os = System.getProperty("os.name").lowercase()
            val proc = when {
                os.contains("windows") -> ProcessBuilder("cmd", "/c", command).redirectErrorStream(true).start()
                else -> ProcessBuilder("sh", "-c", command).redirectErrorStream(true).start()
            }
            val output = proc.inputStream.bufferedReader().readText()
            if (!proc.waitFor(timeoutSeconds.toLong(), TimeUnit.SECONDS)) {
                proc.destroy()
            }
            output.trim()
        } catch (e: Exception) {
            "Error: ${e.message}"
        }
    }

    fun showNotification(title: String, message: String): String {
        return try {
            if (java.awt.SystemTray.isSupported()) {
                val tray = java.awt.SystemTray.getSystemTray()
                val image = java.awt.image.BufferedImage(16, 16, java.awt.image.BufferedImage.TYPE_INT_ARGB)
                val g = image.createGraphics()
                g.color = java.awt.Color.BLUE
                g.fillRect(0, 0, 16, 16)
                g.dispose()
                val icon = java.awt.TrayIcon(image, "frankenAI")
                icon.isImageAutoSize = true
                tray.add(icon)
                icon.displayMessage(title, message, java.awt.TrayIcon.MessageType.INFO)
                Thread.sleep(3000)
                tray.remove(icon)
                """{"success":true,"title":"$title"}"""
            } else {
                """{"error":"System tray not supported"}"""
            }
        } catch (e: Exception) {
            """{"error":"${e.message}"}"""
        }
    }

    fun getClipboard(): String {
        return try {
            val clipboard = Toolkit.getDefaultToolkit().systemClipboard
            val contents = clipboard.getContents(null)
            val text = contents?.getTransferData(DataFlavor.stringFlavor) as? String ?: ""
            """{"text":"${text.replace("\"", "\\\"").replace("\n", "\\n")}"}"""
        } catch (e: Exception) {
            """{"error":"${e.message}"}"""
        }
    }

    fun setClipboard(text: String): String {
        return try {
            val clipboard = Toolkit.getDefaultToolkit().systemClipboard
            clipboard.setContents(StringSelection(text), null)
            """{"success":true}"""
        } catch (e: Exception) {
            """{"error":"${e.message}"}"""
        }
    }

    fun listWindows(): String {
        return try {
            val os = System.getProperty("os.name").lowercase()
            val result = when {
                os.contains("windows") -> executeShell("powershell -Command Get-Process | ConvertTo-Json", 10)
                os.contains("mac") -> executeShell("osascript -e 'tell application \"System Events\" to get name of every window of every process whose visible is true'", 10)
                else -> executeShell("wmctrl -l 2>/dev/null || echo 'wmctrl not installed'", 10)
            }
            result
        } catch (e: Exception) {
            """{"error":"${e.message}"}"""
        }
    }

    fun takeScreenshot(savePath: String): String {
        return try {
            val os = System.getProperty("os.name").lowercase()
            val command = when {
                os.contains("windows") -> "powershell -Command \"Add-Type -AssemblyName System.Windows.Forms; \$screen = [System.Windows.Forms.Screen]::PrimaryScreen; \$bmp = New-Object System.Drawing.Bitmap(\$screen.Bounds.Width, \$screen.Bounds.Height); \$gfx = [System.Drawing.Graphics]::FromImage(\$bmp); \$gfx.CopyFromScreen(0,0,0,0,\$screen.Bounds.Size); \$bmp.Save('$savePath')\""
                os.contains("mac") -> "screencapture '$savePath'"
                else -> "scrot '$savePath' 2>/dev/null || gnome-screenshot -f '$savePath' 2>/dev/null || import -window root '$savePath' 2>/dev/null"
            }
            executeShell(command, 15)
            if (File(savePath).exists()) """{"success":true,"path":"$savePath"}""" else """{"error":"Screenshot file not created"}"""
        } catch (e: Exception) {
            """{"error":"${e.message}"}"""
        }
    }

    fun openFile(path: String): String {
        return try {
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().open(File(path))
                """{"success":true,"path":"$path"}"""
            } else {
                executeShell("xdg-open '$path'", 5)
                """{"success":true,"path":"$path"}"""
            }
        } catch (e: Exception) {
            """{"error":"${e.message}"}"""
        }
    }

    fun getSystemInfo(): String {
        return try {
            val os = System.getProperty("os.name")
            val version = System.getProperty("os.version")
            val arch = System.getProperty("os.arch")
            val processors = Runtime.getRuntime().availableProcessors()
            val maxMem = Runtime.getRuntime().maxMemory() / (1024 * 1024)
            val freeMem = Runtime.getRuntime().freeMemory() / (1024 * 1024)
            val totalMem = Runtime.getRuntime().totalMemory() / (1024 * 1024)
            """{"os":"$os","version":"$version","arch":"$arch","processors":$processors,"maxMemoryMB":$maxMem,"freeMemoryMB":$freeMem,"totalMemoryMB":$totalMem}"""
        } catch (e: Exception) {
            """{"error":"${e.message}"}"""
        }
    }
}
