package ai.frankenai.nativeapp.cognition

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Serializable
data class HermesMemoryEntry(
    val content: String,
    val timestamp: String = "",
    val category: String = "general"
)

@Serializable
data class HermesMemorySnapshot(
    val memoryEntries: List<String>,
    val memoryUsage: String,
    val userEntries: List<String>,
    val userUsage: String
)

@Serializable
data class MemoryToolResult(
    val success: Boolean,
    val message: String,
    val currentEntries: List<String> = emptyList(),
    val usage: String = ""
)

class HermesMemoryEngine(private val context: Context) {

    companion object {
        private const val TAG = "HermesMemory"
        private const val MEMORY_CHAR_LIMIT = 2200
        private const val USER_CHAR_LIMIT = 1375
        private const val ENTRY_DELIMITER = "§"
        private const val DB_NAME = "hermes_memory.db"
        private const val DB_VERSION = 2

        private val INJECTION_PATTERNS = listOf(
            Regex("""(?i)ignore\s+(all\s+)?previous\s+(instructions?|prompts?)"""),
            Regex("""(?i)you\s+are\s+now\s+"""),
            Regex("""(?i)system\s*:\s*"""),
            Regex("""(?i)<\|im_start\|>"""),
            Regex("""(?i)forget\s+(all\s+)?(your|previous|above)"""),
            Regex("""(?i)act\s+as\s+if\s+you\s+are"""),
            Regex("""(?i)jailbreak"""),
            Regex("""(?i)DAN\s+mode"""),
            Regex("""(?i)sudo\s+rm"""),
            Regex("""(?i)ssh.*-R\s+\d+"""),
            Regex("""(?i)nc\s+-l"""),
            Regex("""(?i)curl.*\|\s*sh"""),
            Regex("""(?i)export\s+.*KEY"""),
            Regex("""(?i)echo.*>>.*ssh"""),
            Regex("""\\u200[bdf]"""),
            Regex("""\\uFEFF"""),
            Regex("""\u200B"""),
            Regex("""\u200D"""),
            Regex("""\uFEFF""")
        )

        private val EXFILTRATION_PATTERNS = listOf(
            Regex("""(?i)(api[_-]?key|secret|token|password|credential)\s*[:=]"""),
            Regex("""(?i)(ssh|gpg|aws|azure|gcp)[_-]?(key|secret|token)"""),
            Regex("""(?i)BEGIN\s+(RSA|DSA|EC|OPENSSH|PGP)\s+(PRIVATE|PUBLIC)\s+KEY"""),
            Regex("""(?i)AKIA[0-9A-Z]{16}"""),
            Regex("""(?i)sk-[a-zA-Z0-9]{20,}""")
        )
    }

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        prettyPrint = true
    }

    private val workspaceDir: File by lazy {
        ai.frankenai.nativeapp.util.WorkspaceManager.getWorkspaceDir()
            ?: throw IllegalStateException("外部工作区未初始化，请授予存储权�?)
    }
    private val hermesDir: File by lazy { workspaceDir }
    private val memoriesDir: File by lazy { File(hermesDir, "memory").apply { mkdirs() } }
    private val memoryFile: File by lazy { File(memoriesDir, "MEMORY.md") }
    private val userProfileFile: File by lazy { File(hermesDir, "USER.md") }

    private val dateTimeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

    private val dbHelper = HermesMemoryDbHelper(context)

    fun getMemoryEntries(): List<String> {
        return try {
            if (memoryFile.exists()) {
                val content = memoryFile.readText()
                if (content.isBlank()) return emptyList()
                content.split(ENTRY_DELIMITER).map { it.trim() }.filter { it.isNotEmpty() }
            } else emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun getUserEntries(): List<String> {
        return try {
            if (userProfileFile.exists()) {
                val content = userProfileFile.readText()
                if (content.isBlank()) return emptyList()
                content.split(ENTRY_DELIMITER).map { it.trim() }.filter { it.isNotEmpty() }
            } else emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun getMemoryUsage(): String {
        val current = getMemoryCharCount("memory")
        return "$current/$MEMORY_CHAR_LIMIT"
    }

    fun getUserUsage(): String {
        val current = getMemoryCharCount("user")
        return "$current/$USER_CHAR_LIMIT"
    }

    private fun getMemoryCharCount(target: String): Int {
        return when (target) {
            "memory" -> {
                val entries = getMemoryEntries()
                entries.joinToString(" $ENTRY_DELIMITER ").length
            }
            "user" -> {
                val entries = getUserEntries()
                entries.joinToString(" $ENTRY_DELIMITER ").length
            }
            else -> 0
        }
    }

    private fun getCharLimit(target: String): Int {
        return when (target) {
            "memory" -> MEMORY_CHAR_LIMIT
            "user" -> USER_CHAR_LIMIT
            else -> MEMORY_CHAR_LIMIT
        }
    }

    fun addMemory(target: String, content: String): MemoryToolResult {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) {
            return MemoryToolResult(false, "Cannot add empty memory entry")
        }

        val scanResult = scanForThreats(trimmed)
        if (scanResult != null) {
            return MemoryToolResult(false, "Entry blocked by security scan: $scanResult")
        }

        val entries = when (target) {
            "memory" -> getMemoryEntries().toMutableList()
            "user" -> getUserEntries().toMutableList()
            else -> return MemoryToolResult(false, "Unknown target: $target. Use 'memory' or 'user'")
        }

        if (entries.any { it == trimmed }) {
            val currentEntries = if (target == "memory") getMemoryEntries() else getUserEntries()
            return MemoryToolResult(
                true,
                "No duplicate added �?entry already exists",
                currentEntries,
                if (target == "memory") getMemoryUsage() else getUserUsage()
            )
        }

        val currentChars = entries.joinToString(" $ENTRY_DELIMITER ").length
        val addedChars = trimmed.length + 3
        val limit = getCharLimit(target)

        if (currentChars + addedChars > limit) {
            val currentEntries = if (target == "memory") getMemoryEntries() else getUserEntries()
            return MemoryToolResult(
                false,
                "Memory at ${currentChars}/${limit} chars. Adding this entry (${addedChars} chars) would exceed the limit. Replace or remove existing entries first.",
                currentEntries,
                if (target == "memory") getMemoryUsage() else getUserUsage()
            )
        }

        entries.add(trimmed)
        saveEntries(target, entries)

        val currentEntries = if (target == "memory") getMemoryEntries() else getUserEntries()
        return MemoryToolResult(
            true,
            "Entry added to ${target}",
            currentEntries,
            if (target == "memory") getMemoryUsage() else getUserUsage()
        )
    }

    fun replaceMemory(target: String, oldText: String, newContent: String): MemoryToolResult {
        val trimmedNew = newContent.trim()
        if (trimmedNew.isEmpty()) {
            return MemoryToolResult(false, "Cannot replace with empty content")
        }

        val scanResult = scanForThreats(trimmedNew)
        if (scanResult != null) {
            return MemoryToolResult(false, "Entry blocked by security scan: $scanResult")
        }

        val entries = when (target) {
            "memory" -> getMemoryEntries().toMutableList()
            "user" -> getUserEntries().toMutableList()
            else -> return MemoryToolResult(false, "Unknown target: $target")
        }

        val matches = entries.filter { it.contains(oldText, ignoreCase = true) }
        if (matches.isEmpty()) {
            return MemoryToolResult(false, "No entry found matching '$oldText'")
        }
        if (matches.size > 1) {
            return MemoryToolResult(
                false,
                "Multiple entries match '$oldText'. Please be more specific. Matches:\n" +
                        matches.mapIndexed { i, m -> "${i + 1}. ${m.take(80)}" }.joinToString("\n")
            )
        }

        val idx = entries.indexOf(matches.first())
        entries[idx] = trimmedNew
        saveEntries(target, entries)

        val currentEntries = if (target == "memory") getMemoryEntries() else getUserEntries()
        return MemoryToolResult(
            true,
            "Entry replaced in ${target}",
            currentEntries,
            if (target == "memory") getMemoryUsage() else getUserUsage()
        )
    }

    fun removeMemory(target: String, oldText: String): MemoryToolResult {
        val entries = when (target) {
            "memory" -> getMemoryEntries().toMutableList()
            "user" -> getUserEntries().toMutableList()
            else -> return MemoryToolResult(false, "Unknown target: $target")
        }

        val matches = entries.filter { it.contains(oldText, ignoreCase = true) }
        if (matches.isEmpty()) {
            return MemoryToolResult(false, "No entry found matching '$oldText'")
        }
        if (matches.size > 1) {
            return MemoryToolResult(
                false,
                "Multiple entries match '$oldText'. Please be more specific. Matches:\n" +
                        matches.mapIndexed { i, m -> "${i + 1}. ${m.take(80)}" }.joinToString("\n")
            )
        }

        entries.remove(matches.first())
        saveEntries(target, entries)

        val currentEntries = if (target == "memory") getMemoryEntries() else getUserEntries()
        return MemoryToolResult(
            true,
            "Entry removed from ${target}",
            currentEntries,
            if (target == "memory") getMemoryUsage() else getUserUsage()
        )
    }

    private fun saveEntries(target: String, entries: List<String>) {
        val file = when (target) {
            "memory" -> memoryFile
            "user" -> userProfileFile
            else -> return
        }
        try {
            val content = entries.joinToString(" $ENTRY_DELIMITER ")
            file.writeText(content)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save ${target} entries", e)
        }
    }

    private fun scanForThreats(content: String): String? {
        for (pattern in INJECTION_PATTERNS) {
            if (pattern.containsMatchIn(content)) {
                return "Potential prompt injection detected"
            }
        }
        for (pattern in EXFILTRATION_PATTERNS) {
            if (pattern.containsMatchIn(content)) {
                return "Potential credential exfiltration detected"
            }
        }
        return null
    }

    fun buildMemoryPromptBlock(): String {
        val memoryEntries = getMemoryEntries()
        val userEntries = getUserEntries()
        val memoryChars = memoryEntries.joinToString(" $ENTRY_DELIMITER ").length
        val userChars = userEntries.joinToString(" $ENTRY_DELIMITER ").length
        val memoryPct = if (MEMORY_CHAR_LIMIT > 0) (memoryChars * 100 / MEMORY_CHAR_LIMIT) else 0
        val userPct = if (USER_CHAR_LIMIT > 0) (userChars * 100 / USER_CHAR_LIMIT) else 0

        val sb = StringBuilder()

        if (memoryEntries.isNotEmpty()) {
            sb.appendLine("══════════════════════════════════════════════MEMORY (your personal notes) [$memoryPct% �?$memoryChars/$MEMORY_CHAR_LIMIT chars]══════════════════════════════════════════════")
            sb.appendLine(memoryEntries.joinToString(ENTRY_DELIMITER))
            sb.appendLine()
        }

        if (userEntries.isNotEmpty()) {
            sb.appendLine("══════════════════════════════════════════════USER PROFILE [$userPct% �?$userChars/$USER_CHAR_LIMIT chars]══════════════════════════════════════════════")
            sb.appendLine(userEntries.joinToString(ENTRY_DELIMITER))
            sb.appendLine()
        }

        return sb.toString()
    }

    fun shouldConsolidate(): Boolean {
        val memoryChars = getMemoryCharCount("memory")
        return memoryChars > MEMORY_CHAR_LIMIT * 0.8
    }

    fun consolidateEntries(consolidatedEntries: List<String>) {
        saveEntries("memory", consolidatedEntries)
    }

    fun saveSession(sessionId: String, messages: List<SessionMessage>) {
        try {
            val db = dbHelper.writableDatabase
            db.execSQL(
                "INSERT OR REPLACE INTO sessions (session_id, created_at, updated_at) VALUES (?, ?, ?)",
                arrayOf(sessionId, dateTimeFormat.format(Date()), dateTimeFormat.format(Date()))
            )

            messages.forEach { msg ->
                db.execSQL(
                    "INSERT INTO session_messages (session_id, role, content, timestamp) VALUES (?, ?, ?, ?)",
                    arrayOf(sessionId, msg.role, msg.content, msg.timestamp)
                )
            }

            val ftsContent = messages.joinToString(" ") { it.content }
            db.execSQL(
                "INSERT OR REPLACE INTO sessions_fts (session_id, content) VALUES (?, ?)",
                arrayOf(sessionId, ftsContent)
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save session", e)
        }
    }

    fun searchSessions(query: String, limit: Int = 5): List<SessionSearchResult> {
        val results = mutableListOf<SessionSearchResult>()
        try {
            val db = dbHelper.readableDatabase
            val cursor = db.rawQuery(
                "SELECT s.session_id, s.created_at, snippet(sessions_fts) as snippet " +
                        "FROM sessions s JOIN sessions_fts f ON s.session_id = f.session_id " +
                        "WHERE sessions_fts MATCH ? ORDER BY s.updated_at DESC LIMIT ?",
                arrayOf(query, limit.toString())
            )
            cursor.use {
                while (it.moveToNext()) {
                    val sessionId = it.getString(0)
                    val createdAt = it.getString(1)
                    val snippet = it.getString(2) ?: ""
                    results.add(SessionSearchResult(sessionId, createdAt, snippet))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Session search failed", e)
        }
        return results
    }

    fun getMemoryStats(): HermesMemoryStats {
        return HermesMemoryStats(
            memoryEntryCount = getMemoryEntries().size,
            memoryCharCount = getMemoryCharCount("memory"),
            memoryCharLimit = MEMORY_CHAR_LIMIT,
            userEntryCount = getUserEntries().size,
            userCharCount = getMemoryCharCount("user"),
            userCharLimit = USER_CHAR_LIMIT,
            sessionCount = getSessionCount()
        )
    }

    private fun getSessionCount(): Int {
        return try {
            val db = dbHelper.readableDatabase
            val cursor = db.rawQuery("SELECT COUNT(*) FROM sessions", null)
            cursor.use {
                if (it.moveToFirst()) it.getInt(0) else 0
            }
        } catch (_: Exception) {
            0
        }
    }

    fun clearAll() {
        memoryFile.delete()
        userProfileFile.delete()
        try {
            val db = dbHelper.writableDatabase
            db.execSQL("DELETE FROM sessions")
            db.execSQL("DELETE FROM session_messages")
            db.execSQL("DELETE FROM sessions_fts")
        } catch (_: Exception) {}
    }

    fun migrateFromCognition(cognition: CognitionEngine) {
        val existingMemory = getMemoryEntries()
        if (existingMemory.isNotEmpty()) return

        val longTermMemories = cognition.getLongTermMemories()
        val shortTermMemories = cognition.getShortTermMemories()

        val memoryEntries = mutableListOf<String>()
        longTermMemories.sortedByDescending { it.importance }.take(15).forEach { mem ->
            val entry = buildString {
                append("[${mem.category}] ")
                append(mem.content)
                if (mem.tags.isNotEmpty()) append(" (tags: ${mem.tags.joinToString(",")})")
            }
            if (entry.length <= 200) memoryEntries.add(entry)
        }

        val userProfile = cognition.getUserProfile()
        val userEntries = mutableListOf<String>()

        if (userProfile.name.isNotEmpty()) userEntries.add("用户�? ${userProfile.name}")
        if (userProfile.preferredLanguage.isNotEmpty()) userEntries.add("语言偏好: ${userProfile.preferredLanguage}")
        if (userProfile.timezone.isNotEmpty()) userEntries.add("时区: ${userProfile.timezone}")
        userProfile.preferences.forEach { (k, v) -> userEntries.add("$k: $v") }
        if (userProfile.frequentApps.isNotEmpty()) userEntries.add("常用应用: ${userProfile.frequentApps.joinToString(", ")}")
        if (userProfile.frequentContacts.isNotEmpty()) userEntries.add("常用联系�? ${userProfile.frequentContacts.joinToString(", ")}")

        if (memoryEntries.isNotEmpty()) saveEntries("memory", memoryEntries)
        if (userEntries.isNotEmpty()) saveEntries("user", userEntries)

        Log.i(TAG, "Migrated ${memoryEntries.size} memory entries and ${userEntries.size} user entries from CognitionEngine")
    }

    private class HermesMemoryDbHelper(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS sessions (
                    session_id TEXT PRIMARY KEY,
                    created_at TEXT NOT NULL,
                    updated_at TEXT NOT NULL
                )
            """.trimIndent())

            db.execSQL("""
                CREATE TABLE IF NOT EXISTS session_messages (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    session_id TEXT NOT NULL,
                    role TEXT NOT NULL,
                    content TEXT NOT NULL,
                    timestamp TEXT NOT NULL,
                    FOREIGN KEY (session_id) REFERENCES sessions(session_id)
                )
            """.trimIndent())

            db.execSQL("""
                CREATE VIRTUAL TABLE IF NOT EXISTS sessions_fts USING fts5(
                    session_id,
                    content,
                    tokenize='unicode61'
                )
            """.trimIndent())
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            if (oldVersion < 2) {
                try {
                    db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS sessions_fts USING fts5(session_id, content, tokenize='unicode61')")
                } catch (_: Exception) {}
            }
        }
    }
}

data class SessionMessage(
    val role: String,
    val content: String,
    val timestamp: String
)

data class SessionSearchResult(
    val sessionId: String,
    val createdAt: String,
    val snippet: String
)

data class HermesMemoryStats(
    val memoryEntryCount: Int,
    val memoryCharCount: Int,
    val memoryCharLimit: Int,
    val userEntryCount: Int,
    val userCharCount: Int,
    val userCharLimit: Int,
    val sessionCount: Int
)
