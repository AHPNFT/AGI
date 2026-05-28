package ai.frankenai.nativeapp.cognition

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Serializable
data class ContextFile(
    val id: String,
    val name: String,
    val content: String,
    val category: String = "general",
    val autoInject: Boolean = true,
    val priority: Int = 5,
    val createdAt: String = "",
    val updatedAt: String = ""
)

class ContextFileManager(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        prettyPrint = true
    }

    private val contextDir = File(context.filesDir, "context").apply { mkdirs() }
    private val contextFile = File(contextDir, "files.json")
    private val dateTimeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

    private val defaultContexts = listOf(
        ContextFile(
            id = "ctx_user_rules",
            name = "user_rules",
            content = "用户偏好和规则：\n- 用中文回复\n- 不要发短信，除非用户明确要求\n- 操作前确认破坏性操作\n- 记住用户说过的偏�?,
            category = "rules",
            autoInject = true,
            priority = 10
        ),
        ContextFile(
            id = "ctx_app_conventions",
            name = "app_conventions",
            content = "常用应用：\n- 微信: com.tencent.mm\n- QQ: com.tencent.mobileqq\n- 抖音: com.ss.android.ugc.aweme\n- 支付�? com.eg.android.AlipayGphone\n- 淘宝: com.taobao.taobao\n- 京东: com.jingdong.app.mall\n- 美团: com.sankuai.meituan\n- 网易云音�? com.netease.cloudmusic\n- 哔哩哔哩: tv.danmaku.bili\n- 高德地图: com.autonavi.minimap",
            category = "conventions",
            autoInject = true,
            priority = 7
        ),
        ContextFile(
            id = "ctx_safety_rules",
            name = "safety_rules",
            content = "安全规则：\n- 不要卸载应用\n- 不要安装未知来源的APK\n- 不要拨打国际长途\n- 不要转账或支付操作\n- 敏感操作需要用户确�?,
            category = "safety",
            autoInject = true,
            priority = 9
        )
    )

    fun getContextFiles(): List<ContextFile> {
        val saved = try {
            if (contextFile.exists()) {
                json.decodeFromString<List<ContextFile>>(contextFile.readText())
            } else emptyList()
        } catch (_: Exception) {
            emptyList()
        }
        if (saved.isEmpty()) {
            saveContextFiles(defaultContexts)
            return defaultContexts
        }
        return saved
    }

    private fun saveContextFiles(files: List<ContextFile>) {
        try {
            contextFile.writeText(json.encodeToString(ListSerializer(ContextFile.serializer()), files))
        } catch (_: Exception) {}
    }

    fun addContextFile(file: ContextFile): ContextFile {
        val files = getContextFiles().toMutableList()
        val newFile = file.copy(
            id = "ctx_${System.currentTimeMillis()}",
            createdAt = dateTimeFormat.format(Date()),
            updatedAt = dateTimeFormat.format(Date())
        )
        files.add(newFile)
        saveContextFiles(files)
        return newFile
    }

    fun updateContextFile(file: ContextFile) {
        val files = getContextFiles().map {
            if (it.id == file.id) file.copy(updatedAt = dateTimeFormat.format(Date())) else it
        }
        saveContextFiles(files)
    }

    fun removeContextFile(id: String) {
        val files = getContextFiles().filter { it.id != id }
        saveContextFiles(files)
    }

    fun getAutoInjectContext(): String {
        val files = getContextFiles().filter { it.autoInject }
        if (files.isEmpty()) return ""

        val sb = StringBuilder()
        sb.appendLine("\n=== CONTEXT FILES (project rules & conventions) ===")
        files.sortedByDescending { it.priority }.forEach { file ->
            sb.appendLine("--- ${file.name} [${file.category}] ---")
            sb.appendLine(file.content)
            sb.appendLine()
        }
        return sb.toString()
    }

    fun searchContext(query: String): List<ContextFile> {
        val lower = query.lowercase()
        return getContextFiles().filter { file ->
            file.name.lowercase().contains(lower) ||
            file.content.lowercase().contains(lower) ||
            file.category.lowercase().contains(lower)
        }
    }
}
