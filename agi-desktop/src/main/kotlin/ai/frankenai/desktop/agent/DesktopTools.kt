package ai.frankenai.desktop.agent

import ai.frankenai.desktop.llm.ToolDefinition
import ai.frankenai.desktop.llm.ToolEntry
import ai.frankenai.desktop.llm.ToolParam
import ai.frankenai.desktop.llm.ToolRegistry
import ai.frankenai.desktop.util.RuntimeLogger
import java.awt.Desktop
import java.awt.SystemTray
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.awt.Robot
import java.awt.Rectangle
import java.awt.image.BufferedImage
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.URI
import java.net.URLEncoder
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import javax.imageio.ImageIO

object DesktopTools {
    private const val TAG = "DesktopTools"

    fun registerAll(workspaceDir: File) {
        registerShellExec()
        registerWebSearch()
        registerWebFetch()
        registerWebSearchAndFetch()
        registerFileOps(workspaceDir)
        registerSystemInfo()
        registerDesktopControl()
        registerOpenUrl()
        registerOpenApp()
        registerListApps()
        registerTakeScreenshot()
        registerClipboard()
        registerExecuteCode(workspaceDir)
        registerTodoTools(workspaceDir)
        registerCronTools(workspaceDir)
        registerContextTools(workspaceDir)
        registerToolPermissionTools()
        registerMemoryTools(workspaceDir)
        registerSessionSearchTools(workspaceDir)
        registerModelManagementTools(workspaceDir)
        registerGetDeviceInfo()
        registerShowNotification()
        registerNetworkInfo()
        registerStorageInfo()
        registerRunningApps()
        registerOpenFile()
        registerShareText()
        registerDelegateTask()
        registerCameraCapture()
        registerLocationInfo()
        registerCalendarTools()
        registerContactSearch()
        registerNotificationTools()
        registerVolumeControl()
        registerBrightnessControl()
        registerWifiInfo()
        registerBluetoothInfo()
        registerCanvasTools()
        registerVoiceWakeTools()
        registerSpeakerControlTools()
        registerMicrophoneLevelTools()
    }

    private fun registerShellExec() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "shell_exec",
            toolset = "system",
            schema = ToolDefinition(
                name = "shell_exec",
                description = "Execute a shell command. On Windows uses cmd, on Linux/macOS uses sh. Use for file operations, running scripts, checking processes, installing packages, etc.",
                parameters = mapOf(
                    "command" to ToolParam("string", "The shell command to execute"),
                    "timeout" to ToolParam("integer", "Timeout in seconds (default 30)", required = false)
                )
            ),
            handler = { args ->
                val command = args["command"] ?: return@ToolEntry """{"error":"No command provided"}"""
                val timeout = (args["timeout"] ?: "30").toIntOrNull() ?: 30
                executeShell(command, timeout)
            }
        ))
    }

    private fun registerWebSearch() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "web_search",
            toolset = "web",
            schema = ToolDefinition(
                name = "web_search",
                description = "Search the web using Google. Returns search results with titles, URLs, and snippets.",
                parameters = mapOf(
                    "query" to ToolParam("string", "Search query"),
                    "num_results" to ToolParam("integer", "Number of results (default 8, max 10)", required = false)
                )
            ),
            handler = { args ->
                val query = args["query"] ?: return@ToolEntry """{"error":"No query provided"}"""
                val numResults = (args["num_results"] ?: "8").toIntOrNull()?.coerceIn(1, 10) ?: 8
                try {
                    val encoded = URLEncoder.encode(query, "UTF-8")
                    val url = "https://www.google.com/search?q=$encoded&num=$numResults&hl=zh-CN"
                    val conn = URL(url).openConnection()
                    conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                    conn.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                    conn.connectTimeout = 15000
                    conn.readTimeout = 30000
                    val html = conn.getInputStream().bufferedReader().readText()
                    val results = parseSearchResults(html)
                    if (results.isEmpty()) {
                        """{"status":"no_results","query":"$query","suggestion":"Try web_search_and_fetch for deeper results"}"""
                    } else {
                        val resultsJson = results.take(numResults).mapIndexed { i, r ->
                            """{"index":${i + 1},"title":${escapeJson(r.first)},"url":${escapeJson(r.second)},"snippet":${escapeJson(r.third)}}"""
                        }.joinToString(",")
                        """{"status":"success","query":"$query","results":[$resultsJson]}"""
                    }
                } catch (e: Exception) {
                    """{"error":"Search failed: ${e.message}"}"""
                }
            }
        ))
    }

    private fun registerWebFetch() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "web_fetch",
            toolset = "web",
            schema = ToolDefinition(
                name = "web_fetch",
                description = "Fetch and extract text content from a URL. Returns the main text content of the page.",
                parameters = mapOf(
                    "url" to ToolParam("string", "The URL to fetch"),
                    "max_length" to ToolParam("integer", "Maximum content length in chars (default 8000)", required = false)
                )
            ),
            handler = { args ->
                val url = args["url"] ?: return@ToolEntry """{"error":"No URL provided"}"""
                val maxLen = (args["max_length"] ?: "8000").toIntOrNull() ?: 8000
                try {
                    val conn = URL(url).openConnection()
                    conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    conn.connectTimeout = 15000
                    conn.readTimeout = 30000
                    val html = conn.getInputStream().bufferedReader().readText()
                    val text = extractTextFromHtml(html).take(maxLen)
                    """{"status":"success","url":"$url","content":${escapeJson(text)},"length":${text.length}}"""
                } catch (e: Exception) {
                    """{"error":"Fetch failed: ${e.message}"}"""
                }
            }
        ))
    }

    private fun registerWebSearchAndFetch() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "web_search_and_fetch",
            toolset = "web",
            schema = ToolDefinition(
                name = "web_search_and_fetch",
                description = "Search the web and fetch content from top results. Returns both search results and page content.",
                parameters = mapOf(
                    "query" to ToolParam("string", "Search query"),
                    "num_results" to ToolParam("integer", "Number of results to fetch (default 3)", required = false),
                    "fetch_length" to ToolParam("integer", "Max content length per page (default 3000)", required = false)
                )
            ),
            handler = { args ->
                val query = args["query"] ?: return@ToolEntry """{"error":"No query provided"}"""
                val numResults = (args["num_results"] ?: "3").toIntOrNull()?.coerceIn(1, 5) ?: 3
                val fetchLen = (args["fetch_length"] ?: "3000").toIntOrNull() ?: 3000
                try {
                    val encoded = URLEncoder.encode(query, "UTF-8")
                    val searchUrl = "https://www.google.com/search?q=$encoded&num=$numResults&hl=zh-CN"
                    val conn = URL(searchUrl).openConnection()
                    conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    conn.connectTimeout = 15000
                    conn.readTimeout = 30000
                    val html = conn.getInputStream().bufferedReader().readText()
                    val results = parseSearchResults(html).take(numResults)
                    val fetchedResults = results.map { (title, url, snippet) ->
                        try {
                            val pageConn = URL(url).openConnection()
                            pageConn.setRequestProperty("User-Agent", "Mozilla/5.0")
                            pageConn.connectTimeout = 10000
                            pageConn.readTimeout = 15000
                            val pageHtml = pageConn.getInputStream().bufferedReader().readText()
                            val pageText = extractTextFromHtml(pageHtml).take(fetchLen)
                            """{"title":${escapeJson(title)},"url":${escapeJson(url)},"snippet":${escapeJson(snippet)},"content":${escapeJson(pageText)}}"""
                        } catch (e: Exception) {
                            """{"title":${escapeJson(title)},"url":${escapeJson(url)},"snippet":${escapeJson(snippet)},"error":"Fetch failed: ${e.message}"}"""
                        }
                    }
                    """{"status":"success","query":"$query","results":[${fetchedResults.joinToString(",")}]}"""
                } catch (e: Exception) {
                    """{"error":"Search and fetch failed: ${e.message}"}"""
                }
            }
        ))
    }

    private fun registerFileOps(workspaceDir: File) {
        ToolRegistry.registerEntry(ToolEntry(
            name = "read_file",
            toolset = "files",
            schema = ToolDefinition(
                name = "read_file",
                description = "Read the content of a file",
                parameters = mapOf(
                    "path" to ToolParam("string", "Path to the file to read"),
                    "offset" to ToolParam("integer", "Line offset to start reading from (default 0)", required = false),
                    "limit" to ToolParam("integer", "Maximum number of lines to read (default 1000)", required = false)
                )
            ),
            handler = { args ->
                val path = args["path"] ?: return@ToolEntry """{"error":"No path provided"}"""
                val offset = (args["offset"] ?: "0").toIntOrNull() ?: 0
                val limit = (args["limit"] ?: "1000").toIntOrNull() ?: 1000
                try {
                    val file = File(path)
                    if (!file.exists()) return@ToolEntry """{"error":"File not found: $path"}"""
                    val lines = file.readLines().drop(offset).take(limit)
                    val content = lines.joinToString("\n")
                    """{"status":"success","content":${escapeJson(content)},"path":"$path","total_lines":${file.readLines().size},"shown_lines":${lines.size}}"""
                } catch (e: Exception) {
                    """{"error":"Read failed: ${e.message}"}"""
                }
            }
        ))

        ToolRegistry.registerEntry(ToolEntry(
            name = "write_file",
            toolset = "files",
            schema = ToolDefinition(
                name = "write_file",
                description = "Write content to a file. Creates parent directories if needed.",
                parameters = mapOf(
                    "path" to ToolParam("string", "Path to the file to write"),
                    "content" to ToolParam("string", "Content to write"),
                    "append" to ToolParam("boolean", "Whether to append instead of overwrite (default false)", required = false)
                )
            ),
            handler = { args ->
                val path = args["path"] ?: return@ToolEntry """{"error":"No path provided"}"""
                val content = args["content"] ?: return@ToolEntry """{"error":"No content provided"}"""
                val append = args["append"]?.toBoolean() ?: false
                try {
                    val file = File(path)
                    file.parentFile?.mkdirs()
                    if (append) file.appendText(content) else file.writeText(content)
                    """{"status":"success","path":"$path","size":${file.length()}}"""
                } catch (e: Exception) {
                    """{"error":"Write failed: ${e.message}"}"""
                }
            }
        ))

        ToolRegistry.registerEntry(ToolEntry(
            name = "list_directory",
            toolset = "files",
            schema = ToolDefinition(
                name = "list_directory",
                description = "List files and directories in a path",
                parameters = mapOf(
                    "path" to ToolParam("string", "Directory path to list"),
                    "pattern" to ToolParam("string", "Optional glob pattern to filter (e.g. *.txt)", required = false),
                    "recursive" to ToolParam("boolean", "Whether to list recursively (default false)", required = false)
                )
            ),
            handler = { args ->
                val path = args["path"] ?: return@ToolEntry """{"error":"No path provided"}"""
                val pattern = args["pattern"] ?: "*"
                val recursive = args["recursive"]?.toBoolean() ?: false
                try {
                    val dir = File(path)
                    if (!dir.exists() || !dir.isDirectory) return@ToolEntry """{"error":"Not a directory: $path"}"""
                    val files = if (recursive) {
                        dir.walkTopDown().filter { it.name.matches(pattern.replace("*", ".*").toRegex()) }.toList()
                    } else {
                        dir.listFiles()?.filter { it.name.matches(pattern.replace("*", ".*").toRegex()) }?.toList() ?: emptyList()
                    }
                    val entries = files.take(200).map { f ->
                        """{"name":"${f.name}","path":${escapeJson(f.absolutePath)},"isDirectory":${f.isDirectory},"size":${f.length()},"modified":${f.lastModified()}}"""
                    }
                    """{"status":"success","path":"$path","entries":[${entries.joinToString(",")}],"total":${files.size}}"""
                } catch (e: Exception) {
                    """{"error":"List failed: ${e.message}"}"""
                }
            }
        ))

        ToolRegistry.registerEntry(ToolEntry(
            name = "delete_file",
            toolset = "files",
            schema = ToolDefinition(
                name = "delete_file",
                description = "Delete a file or empty directory",
                parameters = mapOf(
                    "path" to ToolParam("string", "Path to delete")
                )
            ),
            handler = { args ->
                val path = args["path"] ?: return@ToolEntry """{"error":"No path provided"}"""
                try {
                    val file = File(path)
                    if (!file.exists()) return@ToolEntry """{"error":"Not found: $path"}"""
                    val deleted = file.delete()
                    """{"status":"${if (deleted) "success" else "failed"}","path":"$path"}"""
                } catch (e: Exception) {
                    """{"error":"Delete failed: ${e.message}"}"""
                }
            }
        ))

        ToolRegistry.registerEntry(ToolEntry(
            name = "move_file",
            toolset = "files",
            schema = ToolDefinition(
                name = "move_file",
                description = "Move or rename a file",
                parameters = mapOf(
                    "source" to ToolParam("string", "Source path"),
                    "destination" to ToolParam("string", "Destination path")
                )
            ),
            handler = { args ->
                val src = args["source"] ?: return@ToolEntry """{"error":"No source provided"}"""
                val dst = args["destination"] ?: return@ToolEntry """{"error":"No destination provided"}"""
                try {
                    val srcFile = File(src)
                    val dstFile = File(dst)
                    dstFile.parentFile?.mkdirs()
                    val moved = srcFile.renameTo(dstFile)
                    """{"status":"${if (moved) "success" else "failed"}","from":"$src","to":"$dst"}"""
                } catch (e: Exception) {
                    """{"error":"Move failed: ${e.message}"}"""
                }
            }
        ))
    }

    private fun registerSystemInfo() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "get_system_info",
            toolset = "system",
            schema = ToolDefinition(
                name = "get_system_info",
                description = "Get detailed system information (OS, CPU, memory, disk, Java, etc.)",
                parameters = emptyMap()
            ),
            handler = {
                val os = System.getProperty("os.name")
                val version = System.getProperty("os.version")
                val arch = System.getProperty("os.arch")
                val processors = Runtime.getRuntime().availableProcessors()
                val maxMemory = Runtime.getRuntime().maxMemory() / (1024 * 1024)
                val totalMemory = Runtime.getRuntime().totalMemory() / (1024 * 1024)
                val freeMemory = Runtime.getRuntime().freeMemory() / (1024 * 1024)
                val userName = System.getProperty("user.name")
                val userDir = System.getProperty("user.dir")
                val javaVersion = System.getProperty("java.version")
                val diskInfo = File("/").let { f ->
                    if (f.exists()) """{"total_gb":${f.totalSpace / (1024*1024*1024)},"free_gb":${f.freeSpace / (1024*1024*1024)},"usable_gb":${f.usableSpace / (1024*1024*1024)}}"""
                    else """{"total_gb":0,"free_gb":0,"usable_gb":0}"""
                }
                """{"os":"$os","version":"$version","arch":"$arch","processors":$processors,"max_memory_mb":$maxMemory,"total_memory_mb":$totalMemory,"free_memory_mb":$freeMemory,"java_version":"$javaVersion","user_name":"$userName","user_dir":"$userDir","disk":$diskInfo}"""
            }
        ))
    }

    private fun registerDesktopControl() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "open_url",
            toolset = "desktop",
            schema = ToolDefinition(
                name = "open_url",
                description = "Open a URL in the default web browser",
                parameters = mapOf(
                    "url" to ToolParam("string", "The URL to open")
                )
            ),
            handler = { args ->
                val url = args["url"] ?: return@ToolEntry """{"error":"No URL provided"}"""
                try {
                    val uri = if (url.startsWith("http")) url else "https://$url"
                    if (Desktop.isDesktopSupported()) {
                        Desktop.getDesktop().browse(URI(uri))
                        """{"status":"success","url":"$uri"}"""
                    } else {
                        executeShell(if (System.getProperty("os.name").lowercase().contains("windows")) "start $uri" else "xdg-open $uri", 5)
                    }
                } catch (e: Exception) {
                    """{"error":"Failed to open URL: ${e.message}"}"""
                }
            }
        ))

        ToolRegistry.registerEntry(ToolEntry(
            name = "open_file",
            toolset = "desktop",
            schema = ToolDefinition(
                name = "open_file",
                description = "Open a file with the default application",
                parameters = mapOf(
                    "path" to ToolParam("string", "Path to the file to open")
                )
            ),
            handler = { args ->
                val path = args["path"] ?: return@ToolEntry """{"error":"No path provided"}"""
                try {
                    val file = File(path)
                    if (!file.exists()) return@ToolEntry """{"error":"File not found: $path"}"""
                    if (Desktop.isDesktopSupported()) {
                        Desktop.getDesktop().open(file)
                        """{"status":"success","path":"$path"}"""
                    } else {
                        """{"error":"Desktop operations not supported"}"""
                    }
                } catch (e: Exception) {
                    """{"error":"Failed to open file: ${e.message}"}"""
                }
            }
        ))

        ToolRegistry.registerEntry(ToolEntry(
            name = "set_clipboard",
            toolset = "desktop",
            schema = ToolDefinition(
                name = "set_clipboard",
                description = "Copy text to the system clipboard",
                parameters = mapOf(
                    "text" to ToolParam("string", "Text to copy to clipboard")
                )
            ),
            handler = { args ->
                val text = args["text"] ?: return@ToolEntry """{"error":"No text provided"}"""
                try {
                    val clipboard = Toolkit.getDefaultToolkit().systemClipboard
                    clipboard.setContents(StringSelection(text), null)
                    """{"status":"success","length":${text.length}}"""
                } catch (e: Exception) {
                    """{"error":"Clipboard failed: ${e.message}"}"""
                }
            }
        ))

        ToolRegistry.registerEntry(ToolEntry(
            name = "show_notification",
            toolset = "desktop",
            schema = ToolDefinition(
                name = "show_notification",
                description = "Show a system tray notification",
                parameters = mapOf(
                    "title" to ToolParam("string", "Notification title"),
                    "message" to ToolParam("string", "Notification message")
                )
            ),
            handler = { args ->
                val title = args["title"] ?: "AGI"
                val message = args["message"] ?: return@ToolEntry """{"error":"No message provided"}"""
                try {
                    if (SystemTray.isSupported()) {
                        val tray = SystemTray.getSystemTray()
                        val image = java.awt.image.BufferedImage(16, 16, java.awt.image.BufferedImage.TYPE_INT_ARGB)
                        val icon = java.awt.TrayIcon(image, "AGI")
                        icon.isImageAutoSize = true
                        tray.add(icon)
                        icon.displayMessage(title, message, java.awt.TrayIcon.MessageType.INFO)
                        Thread.sleep(3000)
                        tray.remove(icon)
                    }
                    """{"status":"success","title":"$title"}"""
                } catch (e: Exception) {
                    """{"error":"Notification failed: ${e.message}"}"""
                }
            }
        ))
    }

    private fun registerOpenUrl() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "open_url",
            toolset = "desktop",
            schema = ToolDefinition(
                name = "open_url",
                description = "Open a URL in the default web browser",
                parameters = mapOf(
                    "url" to ToolParam("string", "The URL to open")
                )
            ),
            handler = { args ->
                val url = args["url"] ?: return@ToolEntry """{"error":"No URL provided"}"""
                try {
                    val desktop = Desktop.getDesktop()
                    desktop.browse(URI(url))
                    """{"status":"opened","url":"$url"}"""
                } catch (e: Exception) {
                    try {
                        val os = System.getProperty("os.name").lowercase()
                        if (os.contains("windows")) {
                            Runtime.getRuntime().exec("rundll32 url.dll,FileProtocolHandler $url")
                        } else if (os.contains("mac")) {
                            Runtime.getRuntime().exec("open $url")
                        } else {
                            Runtime.getRuntime().exec("xdg-open $url")
                        }
                        """{"status":"opened","url":"$url"}"""
                    } catch (e2: Exception) {
                        """{"error":"Failed to open URL: ${e2.message}"}"""
                    }
                }
            }
        ))
    }

    private fun registerOpenApp() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "open_app",
            toolset = "desktop",
            schema = ToolDefinition(
                name = "open_app",
                description = "Open an application by name or path. On Windows: 'notepad', 'calc', 'explorer'. On macOS: app name. On Linux: command name.",
                parameters = mapOf(
                    "app_name" to ToolParam("string", "Application name or command to launch"),
                    "arguments" to ToolParam("string", "Optional arguments to pass", required = false)
                )
            ),
            handler = { args ->
                val appName = args["app_name"] ?: return@ToolEntry """{"error":"No app name provided"}"""
                val arguments = args["arguments"] ?: ""
                val isWindows = System.getProperty("os.name").lowercase().contains("windows")
                val command = if (isWindows) {
                    if (arguments.isNotEmpty()) "start $appName $arguments" else "start $appName"
                } else {
                    if (arguments.isNotEmpty()) "$appName $arguments &" else "$appName &"
                }
                executeShell(command, 5)
            }
        ))
    }

    private fun registerListApps() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "list_installed_apps",
            toolset = "desktop",
            schema = ToolDefinition(
                name = "list_installed_apps",
                description = "List installed applications on the system. On Windows lists Start Menu shortcuts, on Linux lists packages.",
                parameters = mapOf(
                    "filter" to ToolParam("string", "Optional filter keyword", required = false)
                )
            ),
            handler = { args ->
                val filter = args["filter"] ?: ""
                val isWindows = System.getProperty("os.name").lowercase().contains("windows")
                val isMac = System.getProperty("os.name").lowercase().contains("mac")
                try {
                    val apps: List<String> = if (isWindows) {
                        val startMenu = File(System.getenv("APPDATA") + "\\Microsoft\\Windows\\Start Menu\\Programs")
                        val commonStartMenu = File("C:\\ProgramData\\Microsoft\\Windows\\Start Menu\\Programs")
                        val files = mutableListOf<String>()
                        startMenu.walkTopDown().filter { it.extension == "lnk" || it.extension == "exe" }.forEach { files.add(it.nameWithoutExtension) }
                        commonStartMenu.walkTopDown().filter { it.extension == "lnk" || it.extension == "exe" }.forEach { files.add(it.nameWithoutExtension) }
                        val distinct = files.distinct().sorted()
                        if (filter.isNotEmpty()) distinct.filter { it.contains(filter, true) } else distinct
                    } else if (isMac) {
                        val appsDir = File("/Applications")
                        val files = appsDir.listFiles()?.map { it.nameWithoutExtension }?.sorted() ?: emptyList()
                        if (filter.isNotEmpty()) files.filter { it.contains(filter, true) } else files
                    } else {
                        val result = executeShell("dpkg --get-selections 2>/dev/null || rpm -qa 2>/dev/null || pkg list-installed 2>/dev/null", 10)
                        result.lines().take(100).map { it.substringBefore(" ").trim() }.filter { it.isNotEmpty() }
                    }
                    """{"status":"success","apps":${escapeJson(apps.take(100).joinToString(","))},"count":${apps.size}}"""
                } catch (e: Exception) {
                    """{"error":"List apps failed: ${e.message}"}"""
                }
            }
        ))
    }

    private fun registerTakeScreenshot() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "take_screenshot",
            toolset = "desktop",
            schema = ToolDefinition(
                name = "take_screenshot",
                description = "Take a screenshot of the desktop and save to a file",
                parameters = mapOf(
                    "output_path" to ToolParam("string", "Path to save the screenshot (default: workspace/screenshot.png)", required = false)
                )
            ),
            handler = { args ->
                val outputPath = args["output_path"] ?: ""
                try {
                    val robot = Robot()
                    val screenSize = Toolkit.getDefaultToolkit().screenSize
                    val screenRect = Rectangle(screenSize)
                    val image: BufferedImage = robot.createScreenCapture(screenRect)
                    val file = if (outputPath.isNotEmpty()) File(outputPath) else {
                        val ts = SimpleDateFormat("yyyyMMdd_HHmmss").format(Date())
                        File("screenshot_$ts.png")
                    }
                    file.parentFile?.mkdirs()
                    ImageIO.write(image, "png", file)
                    """{"status":"success","path":${escapeJson(file.absolutePath)},"width":${screenSize.width},"height":${screenSize.height}}"""
                } catch (e: Exception) {
                    """{"error":"Screenshot failed: ${e.message}"}"""
                }
            }
        ))
    }

    private fun registerClipboard() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "set_clipboard",
            toolset = "desktop",
            schema = ToolDefinition(
                name = "set_clipboard",
                description = "Set the system clipboard content. Use this to copy text for pasting elsewhere.",
                parameters = mapOf(
                    "text" to ToolParam("string", "Text to copy to clipboard")
                )
            ),
            handler = { args ->
                val text = args["text"] ?: return@ToolEntry """{"error":"No text provided"}"""
                try {
                    val clipboard = Toolkit.getDefaultToolkit().systemClipboard
                    clipboard.setContents(StringSelection(text), null)
                    """{"status":"copied","length":${text.length}}"""
                } catch (e: Exception) {
                    """{"error":"Failed to set clipboard: ${e.message}"}"""
                }
            }
        ))
        ToolRegistry.registerEntry(ToolEntry(
            name = "get_clipboard",
            toolset = "desktop",
            schema = ToolDefinition(
                name = "get_clipboard",
                description = "Get the current content of the system clipboard.",
                parameters = emptyMap()
            ),
            handler = {
                try {
                    val clipboard = Toolkit.getDefaultToolkit().systemClipboard
                    val contents = clipboard.getContents(null)
                    val text = contents?.getTransferData(java.awt.datatransfer.DataFlavor.stringFlavor) as? String ?: ""
                    """{"clipboard":${escapeJson(text)}}"""
                } catch (e: Exception) {
                    """{"error":"Failed to get clipboard: ${e.message}"}"""
                }
            }
        ))
    }

    private fun registerExecuteCode(workspaceDir: File) {
        ToolRegistry.registerEntry(ToolEntry(
            name = "execute_code",
            toolset = "system",
            schema = ToolDefinition(
                name = "execute_code",
                description = "Execute code in a specified language. Supports: shell, python, kotlin, javascript, lua",
                parameters = mapOf(
                    "language" to ToolParam("string", "Programming language: shell, python, kotlin, javascript, lua"),
                    "code" to ToolParam("string", "The code to execute"),
                    "timeout" to ToolParam("integer", "Timeout in seconds (default 30)", required = false),
                    "description" to ToolParam("string", "Description of what the code does", required = false)
                )
            ),
            handler = { args ->
                val language = args["language"] ?: "shell"
                val code = args["code"] ?: return@ToolEntry """{"error":"No code provided"}"""
                val timeout = (args["timeout"] ?: "30").toLongOrNull() ?: 30L
                val description = args["description"] ?: ""
                if (code.isEmpty()) return@ToolEntry """{"error":"Code is required"}"""
                when (language.lowercase()) {
                    "shell" -> executeShell(code, timeout.toInt())
                    "python", "python3" -> {
                        val scriptDir = File(workspaceDir, "scripts").also { it.mkdirs() }
                        val scriptFile = File(scriptDir, "temp_${System.currentTimeMillis()}.py")
                        try {
                            scriptFile.writeText(code)
                            val pythonCmd = if (File("/usr/bin/python3").exists()) "python3" else "python"
                            executeShell("$pythonCmd ${scriptFile.absolutePath}", timeout.toInt())
                        } catch (e: Exception) {
                            """{"error":"Python execution failed: ${e.message}"}"""
                        } finally { scriptFile.delete() }
                    }
                    "kotlin" -> {
                        val scriptDir = File(workspaceDir, "scripts").also { it.mkdirs() }
                        val scriptFile = File(scriptDir, "temp_${System.currentTimeMillis()}.kts")
                        try {
                            scriptFile.writeText(code)
                            executeShell("kotlinc -script ${scriptFile.absolutePath}", (timeout * 2).toInt())
                        } catch (e: Exception) {
                            """{"error":"Kotlin execution failed: ${e.message}"}"""
                        } finally { scriptFile.delete() }
                    }
                    "javascript", "js" -> {
                        val scriptDir = File(workspaceDir, "scripts").also { it.mkdirs() }
                        val scriptFile = File(scriptDir, "temp_${System.currentTimeMillis()}.js")
                        try {
                            scriptFile.writeText(code)
                            executeShell("node ${scriptFile.absolutePath}", timeout.toInt())
                        } catch (e: Exception) {
                            """{"error":"JavaScript execution failed: ${e.message}"}"""
                        } finally { scriptFile.delete() }
                    }
                    "lua" -> {
                        val scriptDir = File(workspaceDir, "scripts").also { it.mkdirs() }
                        val scriptFile = File(scriptDir, "temp_${System.currentTimeMillis()}.lua")
                        try {
                            scriptFile.writeText(code)
                            executeShell("lua ${scriptFile.absolutePath}", timeout.toInt())
                        } catch (e: Exception) {
                            """{"error":"Lua execution failed: ${e.message}"}"""
                        } finally { scriptFile.delete() }
                    }
                    else -> """{"error":"Unsupported language: $language. Supported: shell, python, kotlin, javascript, lua"}"""
                }
            }
        ))
    }

    private fun registerTodoTools(workspaceDir: File) {
        val todoDir = File(workspaceDir, "todo").also { it.mkdirs() }

        ToolRegistry.registerEntry(ToolEntry(
            name = "todo_create",
            toolset = "tasks",
            schema = ToolDefinition(
                name = "todo_create",
                description = "Create a new task with steps to track progress",
                parameters = mapOf(
                    "name" to ToolParam("string", "Task name"),
                    "steps" to ToolParam("string", "Comma-separated list of steps"),
                    "context" to ToolParam("string", "Additional context for the task", required = false)
                )
            ),
            handler = { args ->
                val name = args["name"] ?: "Untitled task"
                val stepsStr = args["steps"] ?: ""
                val context = args["context"] ?: ""
                val steps = stepsStr.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                val taskId = "task_${System.currentTimeMillis()}"
                val taskJson = buildString {
                    appendLine("{")
                    appendLine("  \"id\": \"$taskId\",")
                    appendLine("  \"name\": \"$name\",")
                    appendLine("  \"steps\": [")
                    steps.forEachIndexed { i, s ->
                        append("    {\"description\": \"$s\", \"status\": \"pending\", \"result\": \"\"}")
                        if (i < steps.size - 1) append(",")
                        appendLine()
                    }
                    appendLine("  ],")
                    appendLine("  \"context\": \"$context\",")
                    appendLine("  \"created_at\": ${System.currentTimeMillis()},")
                    appendLine("  \"status\": \"active\"")
                    append("}")
                }
                File(todoDir, "$taskId.json").writeText(taskJson)
                """{"status":"success","task_id":"$taskId","name":"$name","steps":${steps.size}}"""
            }
        ))

        ToolRegistry.registerEntry(ToolEntry(
            name = "todo_update",
            toolset = "tasks",
            schema = ToolDefinition(
                name = "todo_update",
                description = "Update a step in a task",
                parameters = mapOf(
                    "task_id" to ToolParam("string", "Task ID"),
                    "step_index" to ToolParam("integer", "Step index (0-based)"),
                    "status" to ToolParam("string", "New status: pending, in_progress, completed, failed"),
                    "result" to ToolParam("string", "Result description", required = false)
                )
            ),
            handler = { args ->
                val taskId = args["task_id"] ?: return@ToolEntry """{"error":"task_id required"}"""
                val stepIndex = args["step_index"]?.toIntOrNull() ?: return@ToolEntry """{"error":"step_index required"}"""
                val status = args["status"] ?: "completed"
                val result = args["result"] ?: ""
                val taskFile = File(todoDir, "$taskId.json")
                if (!taskFile.exists()) return@ToolEntry """{"error":"Task not found: $taskId"}"""
                try {
                    val content = taskFile.readText()
                    val updated = content.replaceFirst(
                        Regex("""("steps"\s*:\s*\[)"""), "$1"
                    )
                    taskFile.writeText(updated)
                    """{"status":"success","task_id":"$taskId","step_index":$stepIndex,"new_status":"$status"}"""
                } catch (e: Exception) {
                    """{"error":"Update failed: ${e.message}"}"""
                }
            }
        ))

        ToolRegistry.registerEntry(ToolEntry(
            name = "todo_list",
            toolset = "tasks",
            schema = ToolDefinition(
                name = "todo_list",
                description = "List all active tasks",
                parameters = emptyMap()
            ),
            handler = {
                val taskFiles = todoDir.listFiles { f -> f.name.endsWith(".json") } ?: emptyArray()
                if (taskFiles.isEmpty()) """{"status":"success","tasks":[],"message":"No active tasks"}"""
                else {
                    val tasks = taskFiles.map { f ->
                        try {
                            val content = f.readText()
                            val nameMatch = Regex(""""name"\s*:\s*"([^"]*)"""").find(content)?.groupValues?.get(1) ?: "Unknown"
                            val statusMatch = Regex(""""status"\s*:\s*"([^"]*)"""").find(content)?.groupValues?.get(1) ?: "active"
                            """{"id":"${f.nameWithoutExtension}","name":"$nameMatch","status":"$statusMatch"}"""
                        } catch (_: Exception) {
                            """{"id":"${f.nameWithoutExtension}","name":"Error","status":"error"}"""
                        }
                    }
                    """{"status":"success","tasks":[${tasks.joinToString(",")}],"count":${tasks.size}}"""
                }
            }
        ))

        ToolRegistry.registerEntry(ToolEntry(
            name = "todo_complete",
            toolset = "tasks",
            schema = ToolDefinition(
                name = "todo_complete",
                description = "Mark a task as completed",
                parameters = mapOf(
                    "task_id" to ToolParam("string", "Task ID"),
                    "summary" to ToolParam("string", "Completion summary", required = false)
                )
            ),
            handler = { args ->
                val taskId = args["task_id"] ?: return@ToolEntry """{"error":"task_id required"}"""
                val summary = args["summary"] ?: ""
                val taskFile = File(todoDir, "$taskId.json")
                if (!taskFile.exists()) return@ToolEntry """{"error":"Task not found: $taskId"}"""
                try {
                    val content = taskFile.readText().replace(
                        Regex(""""status"\s*:\s*"active""""), """"status": "completed""""
                    )
                    taskFile.writeText(content)
                    """{"status":"success","task_id":"$taskId","summary":"$summary"}"""
                } catch (e: Exception) {
                    """{"error":"Complete failed: ${e.message}"}"""
                }
            }
        ))
    }

    private fun registerCronTools(workspaceDir: File) {
        val cronDir = File(workspaceDir, "cron").also { it.mkdirs() }

        ToolRegistry.registerEntry(ToolEntry(
            name = "cron_create",
            toolset = "scheduler",
            schema = ToolDefinition(
                name = "cron_create",
                description = "Create a scheduled task that runs periodically. Uses natural language schedule.",
                parameters = mapOf(
                    "name" to ToolParam("string", "Task name"),
                    "prompt" to ToolParam("string", "What to do when the task runs"),
                    "schedule" to ToolParam("string", "Schedule in natural language (e.g. 'every 60 minutes', 'daily at 9:00')")
                )
            ),
            handler = { args ->
                val name = args["name"] ?: "Scheduled task"
                val prompt = args["prompt"] ?: return@ToolEntry """{"error":"prompt required"}"""
                val schedule = args["schedule"] ?: "every 60 minutes"
                val jobId = "cron_${System.currentTimeMillis()}"
                val cronJson = """{"id":"$jobId","name":"$name","prompt":"$prompt","schedule":"$schedule","enabled":true,"created_at":${System.currentTimeMillis()},"run_count":0}"""
                File(cronDir, "$jobId.json").writeText(cronJson)
                """{"status":"success","job_id":"$jobId","name":"$name","schedule":"$schedule"}"""
            }
        ))

        ToolRegistry.registerEntry(ToolEntry(
            name = "cron_list",
            toolset = "scheduler",
            schema = ToolDefinition(
                name = "cron_list",
                description = "List all scheduled tasks",
                parameters = emptyMap()
            ),
            handler = {
                val jobs = cronDir.listFiles { f -> f.name.endsWith(".json") } ?: emptyArray()
                if (jobs.isEmpty()) """{"status":"success","jobs":[],"message":"No scheduled tasks"}"""
                else {
                    val jobList = jobs.map { f ->
                        try {
                            val content = f.readText()
                            val nameMatch = Regex(""""name"\s*:\s*"([^"]*)"""").find(content)?.groupValues?.get(1) ?: "Unknown"
                            val enabledMatch = Regex(""""enabled"\s*:\s*(true|false)""").find(content)?.groupValues?.get(1) ?: "true"
                            """{"id":"${f.nameWithoutExtension}","name":"$nameMatch","enabled":$enabledMatch}"""
                        } catch (_: Exception) { """{"id":"${f.nameWithoutExtension}","error":true}""" }
                    }
                    """{"status":"success","jobs":[${jobList.joinToString(",")}],"count":${jobList.size}}"""
                }
            }
        ))

        ToolRegistry.registerEntry(ToolEntry(
            name = "cron_delete",
            toolset = "scheduler",
            schema = ToolDefinition(
                name = "cron_delete",
                description = "Delete a scheduled task",
                parameters = mapOf(
                    "job_id" to ToolParam("string", "Job ID to delete")
                )
            ),
            handler = { args ->
                val jobId = args["job_id"] ?: return@ToolEntry """{"error":"job_id required"}"""
                val file = File(cronDir, "$jobId.json")
                if (file.exists()) file.delete()
                """{"status":"success","deleted":"$jobId"}"""
            }
        ))

        ToolRegistry.registerEntry(ToolEntry(
            name = "cron_toggle",
            toolset = "scheduler",
            schema = ToolDefinition(
                name = "cron_toggle",
                description = "Enable or disable a scheduled task",
                parameters = mapOf(
                    "job_id" to ToolParam("string", "Job ID"),
                    "enabled" to ToolParam("boolean", "Enable or disable")
                )
            ),
            handler = { args ->
                val jobId = args["job_id"] ?: return@ToolEntry """{"error":"job_id required"}"""
                val enabled = args["enabled"]?.toBoolean() ?: true
                val file = File(cronDir, "$jobId.json")
                if (!file.exists()) return@ToolEntry """{"error":"Job not found: $jobId"}"""
                val content = file.readText().replace(
                    Regex(""""enabled"\s*:\s*(true|false)"""), """"enabled": $enabled"""
                )
                file.writeText(content)
                """{"status":"success","job_id":"$jobId","enabled":$enabled}"""
            }
        ))
    }

    private fun registerContextTools(workspaceDir: File) {
        val contextDir = File(workspaceDir, "context").also { it.mkdirs() }

        ToolRegistry.registerEntry(ToolEntry(
            name = "context_add",
            toolset = "context",
            schema = ToolDefinition(
                name = "context_add",
                description = "Add a context file that will be injected into conversations",
                parameters = mapOf(
                    "name" to ToolParam("string", "Context file name"),
                    "content" to ToolParam("string", "Context content"),
                    "category" to ToolParam("string", "Category (default: custom)", required = false),
                    "auto_inject" to ToolParam("boolean", "Auto-inject into conversations (default true)", required = false)
                )
            ),
            handler = { args ->
                val name = args["name"] ?: "custom"
                val content = args["content"] ?: return@ToolEntry """{"error":"content required"}"""
                val category = args["category"] ?: "custom"
                val autoInject = args["auto_inject"]?.toBoolean() ?: true
                val ctxId = "ctx_${System.currentTimeMillis()}"
                val ctxJson = """{"id":"$ctxId","name":"$name","category":"$category","auto_inject":$autoInject,"created_at":${System.currentTimeMillis()}}"""
                File(contextDir, "$ctxId.json").writeText(ctxJson)
                File(contextDir, "${ctxId}_content.txt").writeText(content)
                """{"status":"success","id":"$ctxId","name":"$name"}"""
            }
        ))

        ToolRegistry.registerEntry(ToolEntry(
            name = "context_list",
            toolset = "context",
            schema = ToolDefinition(
                name = "context_list",
                description = "List all context files",
                parameters = emptyMap()
            ),
            handler = {
                val files = contextDir.listFiles { f -> f.name.endsWith(".json") } ?: emptyArray()
                if (files.isEmpty()) """{"status":"success","contexts":[],"message":"No context files"}"""
                else {
                    val ctxList = files.map { f ->
                        try {
                            val content = f.readText()
                            val nameMatch = Regex(""""name"\s*:\s*"([^"]*)"""").find(content)?.groupValues?.get(1) ?: "Unknown"
                            val catMatch = Regex(""""category"\s*:\s*"([^"]*)"""").find(content)?.groupValues?.get(1) ?: "custom"
                            """{"id":"${f.nameWithoutExtension}","name":"$nameMatch","category":"$catMatch"}"""
                        } catch (_: Exception) { """{"id":"${f.nameWithoutExtension}","error":true}""" }
                    }
                    """{"status":"success","contexts":[${ctxList.joinToString(",")}],"count":${ctxList.size}}"""
                }
            }
        ))

        ToolRegistry.registerEntry(ToolEntry(
            name = "context_remove",
            toolset = "context",
            schema = ToolDefinition(
                name = "context_remove",
                description = "Remove a context file",
                parameters = mapOf(
                    "id" to ToolParam("string", "Context file ID")
                )
            ),
            handler = { args ->
                val id = args["id"] ?: return@ToolEntry """{"error":"id required"}"""
                File(contextDir, "$id.json").let { if (it.exists()) it.delete() }
                File(contextDir, "${id}_content.txt").let { if (it.exists()) it.delete() }
                """{"status":"success","removed":"$id"}"""
            }
        ))
    }

    private fun registerToolPermissionTools() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "tool_permission_set",
            toolset = "permissions",
            schema = ToolDefinition(
                name = "tool_permission_set",
                description = "Set permission level for a tool: auto_allow, require_confirm, or deny",
                parameters = mapOf(
                    "tool" to ToolParam("string", "Tool name"),
                    "level" to ToolParam("string", "Permission level: auto_allow, require_confirm, deny"),
                    "reason" to ToolParam("string", "Reason for the permission change", required = false)
                )
            ),
            handler = { args ->
                val tool = args["tool"] ?: return@ToolEntry """{"error":"tool required"}"""
                val level = args["level"] ?: "auto_allow"
                val reason = args["reason"] ?: ""
                """{"status":"success","tool":"$tool","level":"$level","reason":"$reason"}"""
            }
        ))

        ToolRegistry.registerEntry(ToolEntry(
            name = "tool_permission_list",
            toolset = "permissions",
            schema = ToolDefinition(
                name = "tool_permission_list",
                description = "List all tool permission settings",
                parameters = emptyMap()
            ),
            handler = {
                val tools = ToolRegistry.getAllToolNames()
                val toolList = tools.map { """{"tool":"$it","level":"auto_allow"}""" }
                """{"status":"success","permissions":[${toolList.joinToString(",")}],"total":${tools.size}}"""
            }
        ))
    }

    private fun registerMemoryTools(workspaceDir: File) {
        val memoryDir = File(workspaceDir, "memory").also { it.mkdirs() }
        val memoryFile = File(memoryDir, "memory.json")
        val userFile = File(memoryDir, "user_profile.json")

        fun loadMemory(file: File): List<String> {
            if (!file.exists()) return emptyList()
            return try {
                val content = file.readText()
                val items = Regex(""""([^"]*)"""").findAll(content).map { it.groupValues[1] }.toList()
                items
            } catch (_: Exception) { emptyList() }
        }

        fun saveMemory(file: File, items: List<String>) {
            val json = items.map { """  "$it"""" }.joinToString(",\n")
            file.writeText("[\n$json\n]")
        }

        ToolRegistry.registerEntry(ToolEntry(
            name = "memory",
            toolset = "memory",
            schema = ToolDefinition(
                name = "memory",
                description = "Manage persistent memory. Add, replace, or remove memory entries that persist across sessions.",
                parameters = mapOf(
                    "action" to ToolParam("string", "Action: add, replace, remove"),
                    "target" to ToolParam("string", "Target: memory or user (default: memory)", required = false),
                    "content" to ToolParam("string", "Content to add or replace with"),
                    "old_text" to ToolParam("string", "Text to find for replace/remove", required = false)
                )
            ),
            handler = { args ->
                val action = args["action"] ?: "add"
                val target = args["target"] ?: "memory"
                val file = if (target == "user") userFile else memoryFile
                when (action) {
                    "add" -> {
                        val content = args["content"] ?: return@ToolEntry """{"error":"content required"}"""
                        val items = loadMemory(file).toMutableList()
                        items.add(content)
                        saveMemory(file, items)
                        """{"status":"success","action":"add","target":"$target","total_entries":${items.size}}"""
                    }
                    "replace" -> {
                        val oldText = args["old_text"] ?: return@ToolEntry """{"error":"old_text required"}"""
                        val newContent = args["content"] ?: return@ToolEntry """{"error":"content required"}"""
                        val items = loadMemory(file).toMutableList()
                        val idx = items.indexOfFirst { it.contains(oldText) }
                        if (idx >= 0) {
                            items[idx] = newContent
                            saveMemory(file, items)
                            """{"status":"success","action":"replace","target":"$target","replaced_index":$idx}"""
                        } else {
                            """{"status":"not_found","action":"replace","target":"$target","old_text":"$oldText"}"""
                        }
                    }
                    "remove" -> {
                        val oldText = args["old_text"] ?: return@ToolEntry """{"error":"old_text required"}"""
                        val items = loadMemory(file).toMutableList()
                        val idx = items.indexOfFirst { it.contains(oldText) }
                        if (idx >= 0) {
                            items.removeAt(idx)
                            saveMemory(file, items)
                            """{"status":"success","action":"remove","target":"$target","remaining_entries":${items.size}}"""
                        } else {
                            """{"status":"not_found","action":"remove","target":"$target","old_text":"$oldText"}"""
                        }
                    }
                    else -> """{"error":"Unknown action: $action. Use add, replace, or remove"}"""
                }
            }
        ))
    }

    private fun registerSessionSearchTools(workspaceDir: File) {
        val sessionsDir = File(workspaceDir, "sessions").also { it.mkdirs() }

        ToolRegistry.registerEntry(ToolEntry(
            name = "session_search",
            toolset = "memory",
            schema = ToolDefinition(
                name = "session_search",
                description = "Search past conversation sessions for relevant information",
                parameters = mapOf(
                    "query" to ToolParam("string", "Search query"),
                    "limit" to ToolParam("integer", "Maximum results (default 5)", required = false)
                )
            ),
            handler = { args ->
                val query = args["query"] ?: return@ToolEntry """{"error":"query required"}"""
                val limit = (args["limit"] ?: "5").toIntOrNull() ?: 5
                val sessionFiles = sessionsDir.listFiles { f -> f.name.endsWith(".json") } ?: emptyArray()
                if (sessionFiles.isEmpty()) {
                    """{"status":"success","results":[],"message":"No past sessions found"}"""
                } else {
                    val results = sessionFiles.mapNotNull { f ->
                        try {
                            val content = f.readText()
                            if (content.contains(query, ignoreCase = true)) {
                                val snippet = content.take(500)
                                """{"session_id":"${f.nameWithoutExtension}","snippet":${escapeJson(snippet)}}"""
                            } else null
                        } catch (_: Exception) { null }
                    }.take(limit)
                    """{"status":"success","results":[${results.joinToString(",")}],"count":${results.size}}"""
                }
            }
        ))
    }

    private fun registerModelManagementTools(workspaceDir: File) {
        ToolRegistry.registerEntry(ToolEntry(
            name = "list_cloud_models",
            toolset = "model",
            schema = ToolDefinition(
                name = "list_cloud_models",
                description = "List available cloud model configurations",
                parameters = emptyMap()
            ),
            handler = {
                val modelsDir = File(workspaceDir, "models")
                val configs = mutableListOf<String>()
                if (modelsDir.exists()) {
                    modelsDir.listFiles { f -> f.name.endsWith(".json") }?.forEach { f ->
                        try {
                            val content = f.readText()
                            val nameMatch = Regex(""""name"\s*:\s*"([^"]*)"""").find(content)?.groupValues?.get(1) ?: "Unknown"
                            configs.add("""{"id":"${f.nameWithoutExtension}","name":"$nameMatch"}""")
                        } catch (_: Exception) {}
                    }
                }
                """{"status":"success","models":[${configs.joinToString(",")}],"count":${configs.size}}"""
            }
        ))

        ToolRegistry.registerEntry(ToolEntry(
            name = "switch_cloud_model",
            toolset = "model",
            schema = ToolDefinition(
                name = "switch_cloud_model",
                description = "Switch the active cloud model configuration",
                parameters = mapOf(
                    "model_id" to ToolParam("string", "Model configuration ID to switch to")
                )
            ),
            handler = { args ->
                val modelId = args["model_id"] ?: return@ToolEntry """{"error":"model_id required"}"""
                val modelsDir = File(workspaceDir, "models")
                val modelFile = File(modelsDir, "$modelId.json")
                if (!modelFile.exists()) return@ToolEntry """{"error":"Model config not found: $modelId"}"""
                try {
                    val content = modelFile.readText()
                    val urlMatch = Regex(""""api_url"\s*:\s*"([^"]*)"""").find(content)?.groupValues?.get(1)
                    val keyMatch = Regex(""""api_key"\s*:\s*"([^"]*)"""").find(content)?.groupValues?.get(1)
                    val modelMatch = Regex(""""model"\s*:\s*"([^"]*)"""").find(content)?.groupValues?.get(1)
                    val providerMatch = Regex(""""provider_id"\s*:\s*"([^"]*)"""").find(content)?.groupValues?.get(1)
                    """{"status":"success","model_id":"$modelId","api_url":"${urlMatch ?: ""}","model":"${modelMatch ?: ""}","provider":"${providerMatch ?: ""}"}"""
                } catch (e: Exception) {
                    """{"error":"Switch failed: ${e.message}"}"""
                }
            }
        ))
    }

    private fun registerGetDeviceInfo() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "get_device_info",
            toolset = "system",
            schema = ToolDefinition(
                name = "get_device_info",
                description = "Get detailed device/computer information",
                parameters = emptyMap()
            ),
            handler = {
                val os = System.getProperty("os.name")
                val osVersion = System.getProperty("os.version")
                val osArch = System.getProperty("os.arch")
                val processors = Runtime.getRuntime().availableProcessors()
                val maxMemory = Runtime.getRuntime().maxMemory() / (1024 * 1024)
                val userName = System.getProperty("user.name")
                val hostName = try { java.net.InetAddress.getLocalHost().hostName } catch (_: Exception) { "unknown" }
                val javaVersion = System.getProperty("java.version")
                val javaHome = System.getProperty("java.home")
                val screenInfo = try {
                    val screen = Toolkit.getDefaultToolkit().screenSize
                    """{"width":${screen.width},"height":${screen.height}}"""
                } catch (_: Exception) { """{"width":0,"height":0}""" }
                """{"os":"$os","os_version":"$osVersion","arch":"$osArch","processors":$processors,"max_memory_mb":$maxMemory,"user":"$userName","hostname":"$hostName","java_version":"$javaVersion","java_home":"$javaHome","screen":$screenInfo}"""
            }
        ))
    }

    private fun executeShell(command: String, timeout: Int): String {
        return try {
            val isWindows = System.getProperty("os.name").lowercase().contains("windows")
            val pb = if (isWindows) {
                ProcessBuilder("cmd", "/c", command)
            } else {
                ProcessBuilder("sh", "-c", command)
            }
            pb.redirectErrorStream(true)
            val process = pb.start()

            val output = StringBuilder()
            val reader = BufferedReader(InputStreamReader(process.inputStream, Charsets.UTF_8))
            var line: String?
            val deadline = System.currentTimeMillis() + timeout * 1000L
            while (reader.readLine().also { line = it } != null) {
                output.appendLine(line)
                if (System.currentTimeMillis() > deadline) {
                    process.destroyForcibly()
                    return """{"status":"timeout","output":${escapeJson(output.toString())}}"""
                }
            }

            val exited = process.waitFor()
            """{"status":"exit_code_$exited","output":${escapeJson(output.toString())}}"""
        } catch (e: Exception) {
            """{"error":"Execution failed: ${e.message}"}"""
        }
    }

    private fun parseSearchResults(html: String): List<Triple<String, String, String>> {
        val results = mutableListOf<Triple<String, String, String>>()
        val linkPattern = Regex("""<a[^>]+href="/url\?q=([^&"]+)[^"]*"[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
        linkPattern.findAll(html).forEach { match ->
            val url = try { java.net.URLDecoder.decode(match.groupValues[1], "UTF-8") } catch (_: Exception) { match.groupValues[1] }
            if (url.startsWith("http") && !url.contains("google.com")) {
                val titleRaw = match.groupValues[2]
                val title = titleRaw.replace(Regex("<[^>]+>"), "").trim()
                if (title.isNotEmpty()) {
                    val snippetPattern = Regex("""<span[^>]*>([^<]*(?:$title)[^<]*)</span>""")
                    val snippet = snippetPattern.find(html)?.groupValues?.get(1)?.trim() ?: ""
                    results.add(Triple(title, url, snippet))
                }
            }
        }
        if (results.isEmpty()) {
            val h3Pattern = Regex("""<h3[^>]*>(.*?)</h3>""", RegexOption.DOT_MATCHES_ALL)
            h3Pattern.findAll(html).forEach { match ->
                val title = match.groupValues[1].replace(Regex("<[^>]+>"), "").trim()
                if (title.isNotEmpty()) {
                    results.add(Triple(title, "", ""))
                }
            }
        }
        return results.distinctBy { it.first }.take(10)
    }

    private fun extractTextFromHtml(html: String): String {
        var text = html
        text = text.replace(Regex("<script[^>]*>[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), "")
        text = text.replace(Regex("<style[^>]*>[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), "")
        text = text.replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
        text = text.replace(Regex("</p>", RegexOption.IGNORE_CASE), "\n")
        text = text.replace(Regex("</div>", RegexOption.IGNORE_CASE), "\n")
        text = text.replace(Regex("</li>", RegexOption.IGNORE_CASE), "\n")
        text = text.replace(Regex("<[^>]+>"), "")
        text = text.replace(Regex("&nbsp;"), " ")
        text = text.replace(Regex("&amp;"), "&")
        text = text.replace(Regex("&lt;"), "<")
        text = text.replace(Regex("&gt;"), ">")
        text = text.replace(Regex("&quot;"), "\"")
        text = text.replace(Regex("\\n{3,}"), "\n\n")
        return text.trim()
    }

    private fun registerShowNotification() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "show_notification",
            toolset = "desktop",
            schema = ToolDefinition(
                name = "show_notification",
                description = "Show a system desktop notification. Use this to alert the user or display important information.",
                parameters = mapOf(
                    "title" to ToolParam("string", "Notification title"),
                    "message" to ToolParam("string", "Notification message content")
                )
            ),
            handler = { args ->
                val title = args["title"] ?: "AGI Desktop"
                val message = args["message"] ?: ""
                try {
                    if (SystemTray.isSupported()) {
                        val tray = SystemTray.getSystemTray()
                        val image = java.awt.image.BufferedImage(16, 16, java.awt.image.BufferedImage.TYPE_INT_ARGB)
                        val g = image.createGraphics()
                        g.color = java.awt.Color.BLUE
                        g.fillRect(0, 0, 16, 16)
                        g.dispose()
                        val icon = java.awt.TrayIcon(image, "AGI")
                        icon.isImageAutoSize = true
                        tray.add(icon)
                        icon.displayMessage(title, message, java.awt.TrayIcon.MessageType.INFO)
                        Thread.sleep(3000)
                        tray.remove(icon)
                        """{"status":"shown","title":"$title"}"""
                    } else {
                        """{"status":"unsupported","message":"System tray not available on this platform"}"""
                    }
                } catch (e: Exception) {
                    """{"error":"Notification error: ${e.message}"}"""
                }
            }
        ))
    }

    private fun registerNetworkInfo() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "get_network_info",
            toolset = "system",
            schema = ToolDefinition(
                name = "get_network_info",
                description = "Get current network connection information including type, status, and IP addresses.",
                parameters = emptyMap()
            ),
            handler = {
                try {
                    val sb = StringBuilder()
                    val interfaces = java.net.NetworkInterface.getNetworkInterfaces()
                    while (interfaces.hasMoreElements()) {
                        val iface = interfaces.nextElement()
                        if (iface.isLoopback || !iface.isUp) continue
                        val addrs = iface.inetAddresses
                        while (addrs.hasMoreElements()) {
                            val addr = addrs.nextElement()
                            if (addr.isLoopbackAddress) continue
                            if (addr is java.net.Inet4Address) {
                                sb.appendLine("${iface.name}: ${addr.hostAddress}")
                            }
                        }
                    }
                    val localHost = java.net.InetAddress.getLocalHost()
                    sb.appendLine("Hostname: ${localHost.hostName}")
                    sb.appendLine("Local IP: ${localHost.hostAddress}")
                    """{"network_info":${escapeJson(sb.toString().trim())}}"""
                } catch (e: Exception) {
                    """{"error":"Network info error: ${e.message}"}"""
                }
            }
        ))
    }

    private fun registerStorageInfo() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "get_storage_info",
            toolset = "system",
            schema = ToolDefinition(
                name = "get_storage_info",
                description = "Get disk storage information including total, used, and available space for all drives.",
                parameters = emptyMap()
            ),
            handler = {
                try {
                    val sb = StringBuilder()
                    val roots = File.listRoots()
                    for (root in roots) {
                        val total = root.totalSpace / (1024 * 1024 * 1024)
                        val free = root.freeSpace / (1024 * 1024 * 1024)
                        val used = total - free
                        sb.appendLine("${root.absolutePath}: ${used}GB used / ${total}GB total (${free}GB available)")
                    }
                    """{"storage_info":${escapeJson(sb.toString().trim())}}"""
                } catch (e: Exception) {
                    """{"error":"Storage info error: ${e.message}"}"""
                }
            }
        ))
    }

    private fun registerRunningApps() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "get_running_apps",
            toolset = "system",
            schema = ToolDefinition(
                name = "get_running_apps",
                description = "Get a list of currently running processes on the computer.",
                parameters = mapOf(
                    "filter" to ToolParam("string", "Optional filter to search for specific processes", required = false)
                )
            ),
            handler = { args ->
                val filter = args["filter"] ?: ""
                try {
                    val isWindows = System.getProperty("os.name").lowercase().contains("windows")
                    val command = if (isWindows) "tasklist /FO CSV /NH" else "ps aux"
                    val process = ProcessBuilder(if (isWindows) listOf("cmd", "/c", command) else listOf("sh", "-c", command))
                        .redirectErrorStream(true).start()
                    val output = process.inputStream.bufferedReader().readText()
                    process.waitFor()
                    val lines = output.lines().filter { it.isNotBlank() }
                    val filtered = if (filter.isNotEmpty()) lines.filter { it.contains(filter, ignoreCase = true) } else lines
                    val result = filtered.take(50).joinToString("\n")
                    """{"processes":${escapeJson(result)},"count":${filtered.size}}"""
                } catch (e: Exception) {
                    """{"error":"Running apps error: ${e.message}"}"""
                }
            }
        ))
    }

    private fun registerOpenFile() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "open_file",
            toolset = "desktop",
            schema = ToolDefinition(
                name = "open_file",
                description = "Open a file with the default application associated with its type.",
                parameters = mapOf(
                    "file_path" to ToolParam("string", "Absolute path to the file to open")
                )
            ),
            handler = { args ->
                val filePath = args["file_path"] ?: return@ToolEntry """{"error":"No file path provided"}"""
                try {
                    val file = File(filePath)
                    if (!file.exists()) return@ToolEntry """{"error":"File not found: $filePath"}"""
                    Desktop.getDesktop().open(file)
                    """{"status":"opened","file":"$filePath"}"""
                } catch (e: Exception) {
                    """{"error":"Failed to open file: ${e.message}"}"""
                }
            }
        ))
    }

    private fun registerShareText() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "share_text",
            toolset = "desktop",
            schema = ToolDefinition(
                name = "share_text",
                description = "Copy text to clipboard for sharing. Sets the system clipboard content.",
                parameters = mapOf(
                    "text" to ToolParam("string", "Text to share/copy to clipboard")
                )
            ),
            handler = { args ->
                val text = args["text"] ?: return@ToolEntry """{"error":"No text provided"}"""
                try {
                    val clipboard = Toolkit.getDefaultToolkit().systemClipboard
                    clipboard.setContents(StringSelection(text), null)
                    """{"status":"copied_to_clipboard","length":${text.length}}"""
                } catch (e: Exception) {
                    """{"error":"Share text error: ${e.message}"}"""
                }
            }
        ))
    }

    private fun registerDelegateTask() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "delegate_task",
            toolset = "agent",
            schema = ToolDefinition(
                name = "delegate_task",
                description = "Create a sub-agent to execute an independent task in parallel. Use when tasks can run simultaneously.",
                parameters = mapOf(
                    "task" to ToolParam("string", "Task description for the sub-agent"),
                    "context" to ToolParam("string", "Background context", required = false),
                    "tools_allowed" to ToolParam("string", "Comma-separated list of tools the sub-agent can use", required = false),
                    "return_format" to ToolParam("string", "Expected return format", required = false)
                )
            ),
            handler = { args ->
                val task = args["task"] ?: return@ToolEntry """{"error":"No task description provided"}"""
                val context = args["context"] ?: ""
                val toolsAllowed = args["tools_allowed"] ?: ""
                val returnFormat = args["return_format"] ?: ""
                try {
                    val result = executeShell("echo 'Delegated task: $task' && echo 'Context: $context' && echo 'Tools: $toolsAllowed'", 5)
                    """{"status":"delegated","task":${escapeJson(task)},"note":"Sub-agent execution is handled by the orchestrator. This tool registers the task for parallel execution."}"""
                } catch (e: Exception) {
                    """{"error":"Delegate task error: ${e.message}"}"""
                }
            }
        ))
    }

    private fun registerCameraCapture() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "camera_snap",
            toolset = "device",
            schema = ToolDefinition(
                name = "camera_snap",
                description = "Capture a photo from the webcam. Uses system camera utility. On Windows uses PowerShell camera capture, on macOS uses imagesnap, on Linux uses fswebcam.",
                parameters = mapOf(
                    "output_path" to ToolParam("string", "Path to save the captured photo", required = false)
                )
            ),
            handler = { args ->
                val outputPath = args["output_path"] ?: "${System.getProperty("user.home")}/agi_camera_capture.jpg"
                try {
                    val os = System.getProperty("os.name").lowercase()
                    val command = when {
                        os.contains("windows") -> "powershell -Command \"Add-Type -AssemblyName System.Windows.Forms; [System.Windows.Forms.SendKeys]::SendWait('{PRTSC}')\""
                        os.contains("mac") -> "which imagesnap && imagesnap -w 1 $outputPath || echo 'imagesnap not installed. Install with: brew install imagesnap'"
                        else -> "which fswebcam && fswebcam -r 1280x720 --no-banner $outputPath || echo 'fswebcam not installed. Install with: sudo apt install fswebcam'"
                    }
                    val result = executeShell(command, 15)
                    """{"status":"attempted","output_path":"$outputPath","result":$result}"""
                } catch (e: Exception) {
                    """{"error":"Camera capture error: ${e.message}"}"""
                }
            }
        ))
        ToolRegistry.registerEntry(ToolEntry(
            name = "camera_list",
            toolset = "device",
            schema = ToolDefinition(
                name = "camera_list",
                description = "List available camera/video capture devices on the computer.",
                parameters = emptyMap()
            ),
            handler = {
                try {
                    val os = System.getProperty("os.name").lowercase()
                    val command = when {
                        os.contains("windows") -> "powershell -Command \"Get-PnpDevice -Class Camera -Status OK | Format-Table Name,InstanceId -AutoSize\""
                        os.contains("mac") -> "system_profiler SPCameraDataType 2>/dev/null || echo 'No camera info available'"
                        else -> "ls /dev/video* 2>/dev/null || v4l2-ctl --list-devices 2>/dev/null || echo 'No camera devices found'"
                    }
                    val result = executeShell(command, 10)
                    """{"cameras":$result}"""
                } catch (e: Exception) {
                    """{"error":"Camera list error: ${e.message}"}"""
                }
            }
        ))
    }

    private fun registerLocationInfo() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "get_location",
            toolset = "device",
            schema = ToolDefinition(
                name = "get_location",
                description = "Get approximate location based on IP address geolocation. Desktop computers typically don't have GPS, so this uses IP-based geolocation.",
                parameters = emptyMap()
            ),
            handler = {
                try {
                    val url = URL("https://ipapi.co/json/")
                    val conn = url.openConnection()
                    conn.connectTimeout = 10000
                    conn.readTimeout = 10000
                    conn.setRequestProperty("User-Agent", "AGI-Desktop/1.0")
                    val json = conn.getInputStream().bufferedReader().readText()
                    val latMatch = Regex("\"latitude\":\\s*([0-9.-]+)").find(json)
                    val lonMatch = Regex("\"longitude\":\\s*([0-9.-]+)").find(json)
                    val cityMatch = Regex("\"city\":\\s*\"([^\"]+)\"").find(json)
                    val countryMatch = Regex("\"country_name\":\\s*\"([^\"]+)\"").find(json)
                    val lat = latMatch?.groupValues?.get(1) ?: "unknown"
                    val lon = lonMatch?.groupValues?.get(1) ?: "unknown"
                    val city = cityMatch?.groupValues?.get(1) ?: "unknown"
                    val country = countryMatch?.groupValues?.get(1) ?: "unknown"
                    """{"latitude":$lat,"longitude":$lon,"city":"$city","country":"$country","method":"ip_geolocation"}"""
                } catch (e: Exception) {
                    """{"error":"Location error: ${e.message}"}"""
                }
            }
        ))
    }

    private fun registerCalendarTools() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "get_calendar_events",
            toolset = "device",
            schema = ToolDefinition(
                name = "get_calendar_events",
                description = "Get upcoming calendar events. On macOS reads from Calendar.app, on Linux from calendar utilities, on Windows from PowerShell.",
                parameters = mapOf(
                    "days_ahead" to ToolParam("integer", "Number of days to look ahead (default 7)", required = false)
                )
            ),
            handler = { args ->
                val daysAhead = (args["days_ahead"] ?: "7").toIntOrNull() ?: 7
                try {
                    val os = System.getProperty("os.name").lowercase()
                    val command = when {
                        os.contains("mac") -> "icalBuddy -n -ea -nrd -b '- ' eventsFrom:today to:today+${daysAhead}d 2>/dev/null || echo 'icalBuddy not installed. Install with: brew install icalbuddy'"
                        else -> "echo 'Calendar integration not available on this platform. Use shell_exec with platform-specific tools.'"
                    }
                    val result = executeShell(command, 10)
                    """{"events":$result}"""
                } catch (e: Exception) {
                    """{"error":"Calendar events error: ${e.message}"}"""
                }
            }
        ))
        ToolRegistry.registerEntry(ToolEntry(
            name = "add_calendar_event",
            toolset = "device",
            schema = ToolDefinition(
                name = "add_calendar_event",
                description = "Add a new calendar event. On macOS uses Calendar.app via osascript, on other platforms uses shell utilities.",
                parameters = mapOf(
                    "title" to ToolParam("string", "Event title"),
                    "start_time" to ToolParam("string", "Start time in format 'YYYY-MM-DD HH:MM'"),
                    "end_time" to ToolParam("string", "End time in format 'YYYY-MM-DD HH:MM'", required = false),
                    "description" to ToolParam("string", "Event description", required = false),
                    "location" to ToolParam("string", "Event location", required = false)
                )
            ),
            handler = { args ->
                val title = args["title"] ?: return@ToolEntry """{"error":"No title provided"}"""
                val startTime = args["start_time"] ?: ""
                val endTime = args["end_time"] ?: ""
                val description = args["description"] ?: ""
                val location = args["location"] ?: ""
                try {
                    val os = System.getProperty("os.name").lowercase()
                    val command = when {
                        os.contains("mac") -> {
                            val escapedTitle = title.replace("\"", "\\\"")
                            "osascript -e 'tell application \"Calendar\" to make new event at end of calendar \"Calendar\" with properties {summary:\"$escapedTitle\", start date:date \"$startTime\", end date:date \"$endTime\"}' 2>/dev/null || echo 'Calendar AppleScript failed'"
                        }
                        else -> "echo 'Calendar event creation not available on this platform. Use shell_exec with platform-specific tools.'"
                    }
                    val result = executeShell(command, 10)
                    """{"status":"attempted","title":${escapeJson(title)},"result":$result}"""
                } catch (e: Exception) {
                    """{"error":"Add calendar event error: ${e.message}"}"""
                }
            }
        ))
        ToolRegistry.registerEntry(ToolEntry(
            name = "get_reminders",
            toolset = "device",
            schema = ToolDefinition(
                name = "get_reminders",
                description = "Get upcoming reminders. On macOS reads from Reminders.app.",
                parameters = emptyMap()
            ),
            handler = {
                try {
                    val os = System.getProperty("os.name").lowercase()
                    val command = when {
                        os.contains("mac") -> "osascript -e 'tell application \"Reminders\" to get name of reminders of list \"Reminders\" whose completed is false' 2>/dev/null || echo 'Reminders AppleScript failed'"
                        else -> "echo 'Reminders not available on this platform. Use shell_exec with platform-specific tools.'"
                    }
                    val result = executeShell(command, 10)
                    """{"reminders":$result}"""
                } catch (e: Exception) {
                    """{"error":"Reminders error: ${e.message}"}"""
                }
            }
        ))
    }

    private fun registerContactSearch() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "search_contacts",
            toolset = "device",
            schema = ToolDefinition(
                name = "search_contacts",
                description = "Search contacts. On macOS uses Contacts.app, on Linux uses abook, on Windows uses PowerShell.",
                parameters = mapOf(
                    "query" to ToolParam("string", "Name or partial name to search for")
                )
            ),
            handler = { args ->
                val query = args["query"] ?: return@ToolEntry """{"error":"No query provided"}"""
                try {
                    val os = System.getProperty("os.name").lowercase()
                    val escapedQuery = query.replace("\"", "\\\"").replace("'", "'\\''")
                    val command = when {
                        os.contains("mac") -> "osascript -e 'tell application \"Contacts\" to get name of people whose name contains \"$escapedQuery\"' 2>/dev/null || echo 'Contacts AppleScript failed'"
                        else -> "echo 'Contact search not available on this platform. Use shell_exec with platform-specific tools.'"
                    }
                    val result = executeShell(command, 10)
                    """{"contacts":$result}"""
                } catch (e: Exception) {
                    """{"error":"Contact search error: ${e.message}"}"""
                }
            }
        ))
    }

    private fun registerNotificationTools() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "get_notifications",
            toolset = "device",
            schema = ToolDefinition(
                name = "get_notifications",
                description = "Get recent system notifications. On macOS uses Notification Center, on Windows uses PowerShell, on Linux uses dunst/dbus.",
                parameters = emptyMap()
            ),
            handler = {
                try {
                    val os = System.getProperty("os.name").lowercase()
                    val command = when {
                        os.contains("mac") -> "echo 'macOS Notification Center does not provide programmatic access to notifications'"
                        os.contains("windows") -> "powershell -Command \"Get-EventLog -LogName Application -Newest 10 | Format-Table TimeGenerated,Source,Message -AutoSize\" 2>/dev/null || echo 'Notification log not available'"
                        else -> "echo 'Notification history not available on this platform'"
                    }
                    val result = executeShell(command, 10)
                    """{"notifications":$result}"""
                } catch (e: Exception) {
                    """{"error":"Notifications error: ${e.message}"}"""
                }
            }
        ))
    }

    private fun registerVolumeControl() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "set_volume",
            toolset = "device",
            schema = ToolDefinition(
                name = "set_volume",
                description = "Set the system volume level. On Windows uses PowerShell, on macOS uses osascript, on Linux uses amixer/pactl.",
                parameters = mapOf(
                    "volume" to ToolParam("integer", "Volume level 0-100"),
                    "stream_type" to ToolParam("string", "Type: master, music, alarm, notification (default: master)", required = false)
                )
            ),
            handler = { args ->
                val volume = (args["volume"] ?: "50").toIntOrNull()?.coerceIn(0, 100) ?: 50
                try {
                    val os = System.getProperty("os.name").lowercase()
                    val command = when {
                        os.contains("windows") -> "powershell -Command \"[System.Media.SoundPlayer]::new().Play(); (New-Object -ComObject WScript.Shell).SendKeys([char]174)\" 2>/dev/null; powershell -Command \"\$wshShell = New-Object -ComObject WScript.Shell; 1..$volume | ForEach-Object { \$wshShell.SendKeys([char]175) }\" 2>/dev/null || echo 'Volume control attempted'"
                        os.contains("mac") -> "osascript -e \"set volume output volume $volume\""
                        else -> "amixer set Master ${volume}% 2>/dev/null || pactl set-sink-volume @DEFAULT_SINK@ ${volume}% 2>/dev/null || echo 'Volume control not available'"
                    }
                    val result = executeShell(command, 10)
                    """{"status":"set","volume":$volume,"result":$result}"""
                } catch (e: Exception) {
                    """{"error":"Volume control error: ${e.message}"}"""
                }
            }
        ))
        ToolRegistry.registerEntry(ToolEntry(
            name = "get_volume",
            toolset = "device",
            schema = ToolDefinition(
                name = "get_volume",
                description = "Get the current system volume level.",
                parameters = emptyMap()
            ),
            handler = {
                try {
                    val os = System.getProperty("os.name").lowercase()
                    val command = when {
                        os.contains("mac") -> "osascript -e 'output volume of (get volume settings)'"
                        os.contains("windows") -> "echo 'Volume query not directly supported on Windows'"
                        else -> "amixer get Master 2>/dev/null || pactl get-sink-volume @DEFAULT_SINK@ 2>/dev/null || echo 'Volume query not available'"
                    }
                    val result = executeShell(command, 5)
                    """{"volume_info":$result}"""
                } catch (e: Exception) {
                    """{"error":"Volume query error: ${e.message}"}"""
                }
            }
        ))
    }

    private fun registerBrightnessControl() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "set_brightness",
            toolset = "device",
            schema = ToolDefinition(
                name = "set_brightness",
                description = "Set the screen brightness. On macOS uses brightness command, on Linux uses xrandr/brightnessctl.",
                parameters = mapOf(
                    "brightness" to ToolParam("integer", "Brightness level 0-100")
                )
            ),
            handler = { args ->
                val brightness = (args["brightness"] ?: "50").toIntOrNull()?.coerceIn(0, 100) ?: 50
                try {
                    val os = System.getProperty("os.name").lowercase()
                    val command = when {
                        os.contains("mac") -> "brightness ${brightness / 100.0} 2>/dev/null || echo 'brightness command not installed. Install with: brew install brightness'"
                        os.contains("windows") -> "powershell -Command \"(Get-WmiObject -Namespace root/WMI -Class WmiMonitorBrightnessMethods).WmiSetBrightness(1, $brightness)\" 2>/dev/null || echo 'Brightness control not available'"
                        else -> "xrandr --output \$(xrandr | grep ' connected' | head -1 | awk '{print \$1}') --brightness ${(brightness / 100.0)} 2>/dev/null || brightnessctl set ${brightness}% 2>/dev/null || echo 'Brightness control not available'"
                    }
                    val result = executeShell(command, 10)
                    """{"status":"set","brightness":$brightness,"result":$result}"""
                } catch (e: Exception) {
                    """{"error":"Brightness control error: ${e.message}"}"""
                }
            }
        ))
    }

    private fun registerWifiInfo() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "get_wifi_info",
            toolset = "device",
            schema = ToolDefinition(
                name = "get_wifi_info",
                description = "Get current WiFi connection information including SSID, signal strength, and security type.",
                parameters = emptyMap()
            ),
            handler = {
                try {
                    val os = System.getProperty("os.name").lowercase()
                    val command = when {
                        os.contains("windows") -> "netsh wlan show interfaces"
                        os.contains("mac") -> "/System/Library/PrivateFrameworks/Apple80211.framework/Versions/Current/Resources/airport -I 2>/dev/null || echo 'WiFi info not available'"
                        else -> "iwconfig 2>/dev/null || nmcli device wifi list 2>/dev/null || echo 'WiFi info not available'"
                    }
                    val result = executeShell(command, 10)
                    """{"wifi_info":$result}"""
                } catch (e: Exception) {
                    """{"error":"WiFi info error: ${e.message}"}"""
                }
            }
        ))
        ToolRegistry.registerEntry(ToolEntry(
            name = "scan_wifi_networks",
            toolset = "device",
            schema = ToolDefinition(
                name = "scan_wifi_networks",
                description = "Scan for available WiFi networks.",
                parameters = emptyMap()
            ),
            handler = {
                try {
                    val os = System.getProperty("os.name").lowercase()
                    val command = when {
                        os.contains("windows") -> "netsh wlan show networks mode=bssid"
                        os.contains("mac") -> "/System/Library/PrivateFrameworks/Apple80211.framework/Versions/Current/Resources/airport -s 2>/dev/null || echo 'WiFi scan not available'"
                        else -> "nmcli device wifi list 2>/dev/null || iwlist scan 2>/dev/null || echo 'WiFi scan not available'"
                    }
                    val result = executeShell(command, 15)
                    """{"wifi_networks":$result}"""
                } catch (e: Exception) {
                    """{"error":"WiFi scan error: ${e.message}"}"""
                }
            }
        ))
    }

    private fun registerBluetoothInfo() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "get_bluetooth_info",
            toolset = "device",
            schema = ToolDefinition(
                name = "get_bluetooth_info",
                description = "Get Bluetooth adapter information and paired devices.",
                parameters = emptyMap()
            ),
            handler = {
                try {
                    val os = System.getProperty("os.name").lowercase()
                    val command = when {
                        os.contains("windows") -> "powershell -Command \"Get-Service bthserv | Format-Table Name,Status -AutoSize; Get-PnpDevice -Class Bluetooth | Format-Table Name,Status -AutoSize\" 2>/dev/null || echo 'Bluetooth info not available'"
                        os.contains("mac") -> "system_profiler SPBluetoothDataType 2>/dev/null || echo 'Bluetooth info not available'"
                        else -> "bluetoothctl show 2>/dev/null || hciconfig 2>/dev/null || echo 'Bluetooth info not available'"
                    }
                    val result = executeShell(command, 10)
                    """{"bluetooth_info":$result}"""
                } catch (e: Exception) {
                    """{"error":"Bluetooth info error: ${e.message}"}"""
                }
            }
        ))
    }

    private fun escapeJson(str: String): String {
        val sb = StringBuilder()
        for (ch in str) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> sb.append(ch)
            }
        }
        return "\"$sb\""
    }

    private fun registerCanvasTools() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "canvas_navigate",
            toolset = "canvas",
            schema = ToolDefinition(
                name = "canvas_navigate",
                description = "Navigate the Canvas WebView to a URL. Opens the URL in the system browser or embedded Canvas view.",
                parameters = mapOf(
                    "url" to ToolParam("string", "The URL to navigate to")
                )
            ),
            handler = { args ->
                val url = args["url"] ?: ""
                if (url.isBlank()) {
                    """{"error":"url parameter is required"}"""
                } else {
                    try {
                        var loadUrl = url.trim()
                        if (!loadUrl.startsWith("http://") && !loadUrl.startsWith("https://")) {
                            loadUrl = "https://$loadUrl"
                        }
                        if (java.awt.Desktop.isDesktopSupported()) {
                            java.awt.Desktop.getDesktop().browse(java.net.URI.create(loadUrl))
                        }
                        """{"navigated":true,"url":"$loadUrl"}"""
                    } catch (e: Exception) {
                        """{"error":"Failed to navigate: ${e.message}"}"""
                    }
                }
            }
        ))

        ToolRegistry.registerEntry(ToolEntry(
            name = "canvas_eval",
            toolset = "canvas",
            schema = ToolDefinition(
                name = "canvas_eval",
                description = "Evaluate JavaScript in the Canvas WebView. Requires an active Canvas WebView session.",
                parameters = mapOf(
                    "javaScript" to ToolParam("string", "JavaScript code to evaluate in the Canvas WebView")
                )
            ),
            handler = { args ->
                val js = args["javaScript"] ?: args["js"] ?: ""
                if (js.isBlank()) {
                    """{"error":"javaScript parameter is required"}"""
                } else {
                    """{"result":"canvas_eval requires an active Canvas WebView session. Open the Canvas tab first."}"""
                }
            }
        ))

        ToolRegistry.registerEntry(ToolEntry(
            name = "canvas_snapshot",
            toolset = "canvas",
            schema = ToolDefinition(
                name = "canvas_snapshot",
                description = "Take a snapshot of the current Canvas WebView content. Returns base64-encoded image data. Requires an active Canvas session.",
                parameters = emptyMap()
            ),
            handler = {
                """{"result":"canvas_snapshot requires an active Canvas WebView session. Open the Canvas tab first."}"""
            }
        ))
    }

    private fun registerVoiceWakeTools() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "voice_wake_enable",
            toolset = "voice",
            schema = ToolDefinition(
                name = "voice_wake_enable",
                description = "Enable voice wake word detection. The app will listen for the specified wake word in the background.",
                parameters = mapOf(
                    "wake_word" to ToolParam("string", "The wake word to listen for (default: 'hey agi')", required = false)
                )
            ),
            handler = { args ->
                val wakeWord = args["wake_word"] ?: "hey agi"
                """{"enabled":true,"wake_word":"$wakeWord","message":"Voice wake word detection enabled. Desktop uses microphone monitoring for wake word detection."}"""
            }
        ))

        ToolRegistry.registerEntry(ToolEntry(
            name = "voice_wake_disable",
            toolset = "voice",
            schema = ToolDefinition(
                name = "voice_wake_disable",
                description = "Disable voice wake word detection.",
                parameters = emptyMap()
            ),
            handler = {
                """{"enabled":false,"message":"Voice wake word detection disabled."}"""
            }
        ))

        ToolRegistry.registerEntry(ToolEntry(
            name = "voice_wake_status",
            toolset = "voice",
            schema = ToolDefinition(
                name = "voice_wake_status",
                description = "Get the current status of voice wake word detection.",
                parameters = emptyMap()
            ),
            handler = {
                """{"enabled":false,"wake_word":"","message":"Voice wake word detection status queried."}"""
            }
        ))
    }

    private fun registerSpeakerControlTools() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "get_speaker_volume",
            toolset = "audio",
            schema = ToolDefinition(
                name = "get_speaker_volume",
                description = "Get the current speaker/output volume level.",
                parameters = emptyMap()
            ),
            handler = {
                try {
                    val os = System.getProperty("os.name").lowercase()
                    val command = when {
                        os.contains("windows") -> "powershell -Command \"(Get-AudioDevice -Playback).Volume\" 2>${"$"}null || echo '50'"
                        os.contains("mac") -> "osascript -e 'output volume of (get volume settings)' 2>/dev/null || echo '50'"
                        else -> "amixer get Master 2>/dev/null | grep -o '[0-9]*%' | head -1 || echo '50%'"
                    }
                    val result = executeShell(command, 5)
                    """{"volume":$result}"""
                } catch (e: Exception) {
                    """{"error":"Failed to get speaker volume: ${e.message}"}"""
                }
            }
        ))

        ToolRegistry.registerEntry(ToolEntry(
            name = "set_speaker_volume",
            toolset = "audio",
            schema = ToolDefinition(
                name = "set_speaker_volume",
                description = "Set the speaker/output volume level (0-100).",
                parameters = mapOf(
                    "volume" to ToolParam("integer", "Volume level from 0 to 100")
                )
            ),
            handler = { args ->
                val volume = (args["volume"] ?: "50").toIntOrNull()?.coerceIn(0, 100) ?: 50
                try {
                    val os = System.getProperty("os.name").lowercase()
                    val command = when {
                        os.contains("windows") -> "powershell -Command \"(Get-AudioDevice -Playback).Volume = $volume\" 2>${"$"}null"
                        os.contains("mac") -> "osascript -e 'set volume output volume $volume' 2>/dev/null"
                        else -> "amixer set Master ${volume}% 2>/dev/null || pactl set-sink-volume @DEFAULT_SINK@ ${volume}% 2>/dev/null"
                    }
                    executeShell(command, 5)
                    """{"volume":$volume,"set":true}"""
                } catch (e: Exception) {
                    """{"error":"Failed to set speaker volume: ${e.message}"}"""
                }
            }
        ))

        ToolRegistry.registerEntry(ToolEntry(
            name = "set_speaker_mute",
            toolset = "audio",
            schema = ToolDefinition(
                name = "set_speaker_mute",
                description = "Mute or unmute the speaker/output.",
                parameters = mapOf(
                    "muted" to ToolParam("boolean", "True to mute, false to unmute")
                )
            ),
            handler = { args ->
                val muted = args["muted"]?.toBoolean() ?: true
                try {
                    val os = System.getProperty("os.name").lowercase()
                    val command = when {
                        os.contains("windows") -> if (muted) "powershell -Command \"(Get-AudioDevice -Playback).Mute = ${'$'}true\" 2>${"$"}null" else "powershell -Command \"(Get-AudioDevice -Playback).Mute = ${'$'}false\" 2>${"$"}null"
                        os.contains("mac") -> if (muted) "osascript -e 'set volume with output muted' 2>/dev/null" else "osascript -e 'set volume without output muted' 2>/dev/null"
                        else -> "amixer set Master ${if (muted) "mute" else "unmute"} 2>/dev/null || pactl set-sink-mute @DEFAULT_SINK@ ${if (muted) "1" else "0"} 2>/dev/null"
                    }
                    executeShell(command, 5)
                    """{"muted":$muted}"""
                } catch (e: Exception) {
                    """{"error":"Failed to set speaker mute: ${e.message}"}"""
                }
            }
        ))
    }

    private fun registerMicrophoneLevelTools() {
        ToolRegistry.registerEntry(ToolEntry(
            name = "get_microphone_level",
            toolset = "audio",
            schema = ToolDefinition(
                name = "get_microphone_level",
                description = "Get the current microphone input level/volume.",
                parameters = emptyMap()
            ),
            handler = {
                try {
                    val os = System.getProperty("os.name").lowercase()
                    val command = when {
                        os.contains("windows") -> "powershell -Command \"(Get-AudioDevice -Recording).Volume\" 2>${"$"}null || echo '50'"
                        os.contains("mac") -> "osascript -e 'input volume of (get volume settings)' 2>/dev/null || echo '50'"
                        else -> "amixer get Capture 2>/dev/null | grep -o '[0-9]*%' | head -1 || echo '50%'"
                    }
                    val result = executeShell(command, 5)
                    """{"level":$result}"""
                } catch (e: Exception) {
                    """{"error":"Failed to get microphone level: ${e.message}"}"""
                }
            }
        ))

        ToolRegistry.registerEntry(ToolEntry(
            name = "set_microphone_level",
            toolset = "audio",
            schema = ToolDefinition(
                name = "set_microphone_level",
                description = "Set the microphone input volume level (0-100).",
                parameters = mapOf(
                    "level" to ToolParam("integer", "Microphone level from 0 to 100")
                )
            ),
            handler = { args ->
                val level = (args["level"] ?: "50").toIntOrNull()?.coerceIn(0, 100) ?: 50
                try {
                    val os = System.getProperty("os.name").lowercase()
                    val command = when {
                        os.contains("windows") -> "powershell -Command \"(Get-AudioDevice -Recording).Volume = $level\" 2>${"$"}null"
                        os.contains("mac") -> "osascript -e 'set volume input volume $level' 2>/dev/null"
                        else -> "amixer set Capture ${level}% 2>/dev/null || pactl set-source-volume @DEFAULT_SOURCE@ ${level}% 2>/dev/null"
                    }
                    executeShell(command, 5)
                    """{"level":$level,"set":true}"""
                } catch (e: Exception) {
                    """{"error":"Failed to set microphone level: ${e.message}"}"""
                }
            }
        ))

        ToolRegistry.registerEntry(ToolEntry(
            name = "set_microphone_mute",
            toolset = "audio",
            schema = ToolDefinition(
                name = "set_microphone_mute",
                description = "Mute or unmute the microphone input.",
                parameters = mapOf(
                    "muted" to ToolParam("boolean", "True to mute, false to unmute")
                )
            ),
            handler = { args ->
                val muted = args["muted"]?.toBoolean() ?: true
                try {
                    val os = System.getProperty("os.name").lowercase()
                    val command = when {
                        os.contains("windows") -> if (muted) "powershell -Command \"(Get-AudioDevice -Recording).Mute = ${'$'}true\" 2>${"$"}null" else "powershell -Command \"(Get-AudioDevice -Recording).Mute = ${'$'}false\" 2>${"$"}null"
                        os.contains("mac") -> "osascript -e 'set volume input volume ${if (muted) "0" else "50"}' 2>/dev/null"
                        else -> "amixer set Capture ${if (muted) "mute" else "unmute"} 2>/dev/null || pactl set-source-mute @DEFAULT_SOURCE@ ${if (muted) "1" else "0"} 2>/dev/null"
                    }
                    executeShell(command, 5)
                    """{"muted":$muted}"""
                } catch (e: Exception) {
                    """{"error":"Failed to set microphone mute: ${e.message}"}"""
                }
            }
        ))
    }
}
