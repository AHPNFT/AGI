package ai.frankenai.nativeapp.user

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Honcho 用户建模系统 �?学习 Hermes 的用户建模能�?
 * 
 * 功能�?
 * 1. 用户画像构建
 * 2. 偏好学习
 * 3. 行为模式分析
 * 4. 个性化推荐
 * 5. 用户记忆关联
 */
object UserProfiler {
    private const val TAG = "UserProfiler"
    private const val PROFILES_DIR = "user_profiles"
    private const val BEHAVIOR_LOG = "behavior_log.jsonl"
    private const val PREFERENCES_FILE = "preferences.json"

    data class UserProfile(
        val id: String,
        val name: String,
        val createdAt: Long,
        val lastActive: Long,
        val interactionCount: Int,
        val preferences: UserPreferences,
        val behaviorPatterns: List<BehaviorPattern>,
        val interests: List<String>,
        val skillUsage: Map<String, Int>,
        val communicationStyle: CommunicationStyle
    )

    data class UserPreferences(
        val language: String,
        val timezone: String,
        val responseLength: ResponseLength,
        val detailLevel: DetailLevel,
        val preferredTools: List<String>,
        val workingHours: WorkingHours,
        val notificationPreferences: NotificationPreferences
    )

    data class BehaviorPattern(
        val pattern: String,
        val frequency: Int,
        val lastObserved: Long,
        val confidence: Double
    )

    data class CommunicationStyle(
        val formality: Formality,
        val verbosity: Verbosity,
        val technicalLevel: TechnicalLevel,
        val preferredLanguage: String
    )

    data class WorkingHours(
        val startHour: Int,
        val endHour: Int,
        val timezone: String
    )

    data class NotificationPreferences(
        val enabled: Boolean,
        val quietHours: Pair<Int, Int>,
        val importantOnly: Boolean
    )

    enum class ResponseLength { SHORT, MEDIUM, LONG }
    enum class DetailLevel { BASIC, MODERATE, COMPREHENSIVE }
    enum class Formality { CASUAL, PROFESSIONAL, FORMAL }
    enum class Verbosity { TERSE, NORMAL, VERBOSE }
    enum class TechnicalLevel { BEGINNER, INTERMEDIATE, EXPERT }

    // 当前用户
    private var currentUser: UserProfile? = null
    private val behaviorLog = mutableListOf<BehaviorEvent>()

    data class BehaviorEvent(
        val timestamp: Long,
        val eventType: String,
        val details: Map<String, Any>
    )

    /**
     * 初始化用户系�?
     */
    suspend fun initialize(context: Context, userId: String = "default") {
        currentUser = loadOrCreateProfile(context, userId)
        loadBehaviorLog(context)
        Log.i(TAG, "User profiler initialized for: $userId")
    }

    /**
     * 记录用户交互
     */
    suspend fun recordInteraction(
        context: Context,
        eventType: String,
        details: Map<String, Any>
    ) {
        val event = BehaviorEvent(
            timestamp = System.currentTimeMillis(),
            eventType = eventType,
            details = details
        )

        behaviorLog.add(event)
        persistBehaviorEvent(context, event)

        // 更新用户画像
        currentUser?.let { profile ->
            val updated = profile.copy(
                lastActive = System.currentTimeMillis(),
                interactionCount = profile.interactionCount + 1
            )
            currentUser = updated
            saveProfile(context, updated)
        }

        // 分析行为模式
        analyzeBehaviorPatterns(context)
    }

    /**
     * 更新用户偏好
     */
    @Suppress("UNCHECKED_CAST")
    suspend fun updatePreference(context: Context, key: String, value: Any) {
        currentUser?.let { profile ->
            val updatedPreferences = when (key) {
                "language" -> profile.preferences.copy(language = value.toString())
                "responseLength" -> profile.preferences.copy(
                    responseLength = ResponseLength.valueOf(value.toString())
                )
                "detailLevel" -> profile.preferences.copy(
                    detailLevel = DetailLevel.valueOf(value.toString())
                )
                "preferredTools" -> profile.preferences.copy(
                    preferredTools = value as? List<String> ?: emptyList()
                )
                else -> profile.preferences
            }

            val updated = profile.copy(preferences = updatedPreferences)
            currentUser = updated
            saveProfile(context, updated)
        }
    }

    /**
     * 获取个性化推荐
     */
    suspend fun getRecommendations(context: Context): List<Recommendation> {
        return withContext(Dispatchers.IO) {
            val profile = currentUser ?: return@withContext emptyList()
            val recommendations = mutableListOf<Recommendation>()

            // 基于使用频率推荐技�?
            profile.skillUsage.entries
                .sortedByDescending { it.value }
                .take(3)
                .forEach { (skill, count) ->
                    recommendations.add(
                        Recommendation(
                            type = "skill",
                            title = "Frequently used: $skill",
                            description = "You've used this skill $count times",
                            priority = count
                        )
                    )
                }

            // 基于行为模式推荐
            profile.behaviorPatterns
                .filter { it.confidence > 0.7 }
                .forEach { pattern ->
                    recommendations.add(
                        Recommendation(
                            type = "pattern",
                            title = "Pattern detected: ${pattern.pattern}",
                            description = "Observed ${pattern.frequency} times",
                            priority = pattern.frequency
                        )
                    )
                }

            // 基于兴趣推荐
            profile.interests.forEach { interest ->
                recommendations.add(
                    Recommendation(
                        type = "interest",
                        title = "Interest: $interest",
                        description = "Based on your interaction history",
                        priority = 1
                    )
                )
            }

            recommendations.sortedByDescending { it.priority }
        }
    }

    /**
     * 获取用户画像摘要
     */
    suspend fun getProfileSummary(context: Context): String {
        return withContext(Dispatchers.IO) {
            val profile = currentUser ?: return@withContext "No user profile found"

            buildString {
                appendLine("👤 User Profile: ${profile.name}")
                appendLine()
                appendLine("  Interactions: ${profile.interactionCount}")
                appendLine("  Last Active: ${formatTimestamp(profile.lastActive)}")
                appendLine()
                appendLine("  Preferences:")
                appendLine("    Language: ${profile.preferences.language}")
                appendLine("    Response Length: ${profile.preferences.responseLength}")
                appendLine("    Detail Level: ${profile.preferences.detailLevel}")
                appendLine()
                appendLine("  Communication Style:")
                appendLine("    Formality: ${profile.communicationStyle.formality}")
                appendLine("    Verbosity: ${profile.communicationStyle.verbosity}")
                appendLine("    Technical Level: ${profile.communicationStyle.technicalLevel}")
                appendLine()
                if (profile.interests.isNotEmpty()) {
                    appendLine("  Interests: ${profile.interests.joinToString(", ")}")
                    appendLine()
                }
                if (profile.behaviorPatterns.isNotEmpty()) {
                    appendLine("  Behavior Patterns:")
                    profile.behaviorPatterns.take(5).forEach { pattern ->
                        appendLine("    �?${pattern.pattern} (${pattern.frequency}x, ${"%.0f".format(pattern.confidence * 100)}%)")
                    }
                }
            }
        }
    }

    /**
     * 分析行为模式
     */
    private suspend fun analyzeBehaviorPatterns(context: Context) {
        withContext(Dispatchers.IO) {
            if (behaviorLog.size < 10) return@withContext

            val patterns = mutableListOf<BehaviorPattern>()

            // 分析时间模式
            val hourDistribution = behaviorLog.groupBy {
                val cal = Calendar.getInstance()
                cal.timeInMillis = it.timestamp
                cal.get(Calendar.HOUR_OF_DAY)
            }
            val peakHours = hourDistribution.maxByOrNull { it.value.size }?.key
            if (peakHours != null) {
                patterns.add(
                    BehaviorPattern(
                        pattern = "Peak activity at hour $peakHours",
                        frequency = hourDistribution[peakHours]?.size ?: 0,
                        lastObserved = System.currentTimeMillis(),
                        confidence = 0.8
                    )
                )
            }

            // 分析常用工具
            val toolUsage = behaviorLog
                .filter { it.eventType == "tool_use" }
                .groupBy { it.details["tool"]?.toString() ?: "unknown" }
                .mapValues { it.value.size }

            toolUsage.entries
                .sortedByDescending { it.value }
                .take(3)
                .forEach { (tool, count) ->
                    patterns.add(
                        BehaviorPattern(
                            pattern = "Frequent tool use: $tool",
                            frequency = count,
                            lastObserved = System.currentTimeMillis(),
                            confidence = minOf(1.0, count / 10.0)
                        )
                    )
                }

            // 更新用户画像
            currentUser?.let { profile ->
                val updated = profile.copy(
                    behaviorPatterns = patterns,
                    skillUsage = toolUsage
                )
                currentUser = updated
                saveProfile(context, updated)
            }
        }
    }

    // ========== 私有方法 ==========

    private suspend fun loadOrCreateProfile(context: Context, userId: String): UserProfile {
        return withContext(Dispatchers.IO) {
            val profileDir = File(context.filesDir, PROFILES_DIR)
            if (!profileDir.exists()) profileDir.mkdirs()

            val profileFile = File(profileDir, "$userId.json")
            if (profileFile.exists()) {
                try {
                    val json = JSONObject(profileFile.readText())
                    parseProfile(json)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to parse profile, creating new one", e)
                    createDefaultProfile(userId)
                }
            } else {
                createDefaultProfile(userId)
            }
        }
    }

    private fun createDefaultProfile(userId: String): UserProfile {
        return UserProfile(
            id = userId,
            name = "User $userId",
            createdAt = System.currentTimeMillis(),
            lastActive = System.currentTimeMillis(),
            interactionCount = 0,
            preferences = UserPreferences(
                language = "en",
                timezone = "UTC",
                responseLength = ResponseLength.MEDIUM,
                detailLevel = DetailLevel.MODERATE,
                preferredTools = emptyList(),
                workingHours = WorkingHours(9, 17, "UTC"),
                notificationPreferences = NotificationPreferences(
                    enabled = true,
                    quietHours = Pair(22, 7),
                    importantOnly = false
                )
            ),
            behaviorPatterns = emptyList(),
            interests = emptyList(),
            skillUsage = emptyMap(),
            communicationStyle = CommunicationStyle(
                formality = Formality.PROFESSIONAL,
                verbosity = Verbosity.NORMAL,
                technicalLevel = TechnicalLevel.INTERMEDIATE,
                preferredLanguage = "en"
            )
        )
    }

    private fun parseProfile(json: JSONObject): UserProfile {
        return UserProfile(
            id = json.getString("id"),
            name = json.getString("name"),
            createdAt = json.getLong("createdAt"),
            lastActive = json.getLong("lastActive"),
            interactionCount = json.getInt("interactionCount"),
            preferences = UserPreferences(
                language = json.getJSONObject("preferences").getString("language"),
                timezone = json.getJSONObject("preferences").getString("timezone"),
                responseLength = ResponseLength.valueOf(
                    json.getJSONObject("preferences").getString("responseLength")
                ),
                detailLevel = DetailLevel.valueOf(
                    json.getJSONObject("preferences").getString("detailLevel")
                ),
                preferredTools = emptyList(),
                workingHours = WorkingHours(9, 17, "UTC"),
                notificationPreferences = NotificationPreferences(
                    enabled = true,
                    quietHours = Pair(22, 7),
                    importantOnly = false
                )
            ),
            behaviorPatterns = emptyList(),
            interests = emptyList(),
            skillUsage = emptyMap(),
            communicationStyle = CommunicationStyle(
                formality = Formality.PROFESSIONAL,
                verbosity = Verbosity.NORMAL,
                technicalLevel = TechnicalLevel.INTERMEDIATE,
                preferredLanguage = json.getJSONObject("preferences").getString("language")
            )
        )
    }

    private suspend fun saveProfile(context: Context, profile: UserProfile) {
        withContext(Dispatchers.IO) {
            try {
                val profileDir = File(context.filesDir, PROFILES_DIR)
                if (!profileDir.exists()) profileDir.mkdirs()

                val profileFile = File(profileDir, "${profile.id}.json")
                val json = JSONObject().apply {
                    put("id", profile.id)
                    put("name", profile.name)
                    put("createdAt", profile.createdAt)
                    put("lastActive", profile.lastActive)
                    put("interactionCount", profile.interactionCount)
                    put("preferences", JSONObject().apply {
                        put("language", profile.preferences.language)
                        put("timezone", profile.preferences.timezone)
                        put("responseLength", profile.preferences.responseLength.name)
                        put("detailLevel", profile.preferences.detailLevel.name)
                    })
                }
                profileFile.writeText(json.toString(2))
            } catch (e: Exception) {
                Log.e(TAG, "Failed to save profile", e)
            }
        }
    }

    private suspend fun loadBehaviorLog(context: Context) {
        withContext(Dispatchers.IO) {
            try {
                val logFile = File(context.filesDir, BEHAVIOR_LOG)
                if (logFile.exists()) {
                    behaviorLog.clear()
                    logFile.readLines().forEach { line ->
                        try {
                            val json = JSONObject(line)
                            behaviorLog.add(
                                BehaviorEvent(
                                    timestamp = json.getLong("timestamp"),
                                    eventType = json.getString("eventType"),
                                    details = emptyMap()
                                )
                            )
                        } catch (e: Exception) {
                            // Skip malformed lines
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load behavior log", e)
            }
        }
    }

    private suspend fun persistBehaviorEvent(context: Context, event: BehaviorEvent) {
        withContext(Dispatchers.IO) {
            try {
                val logFile = File(context.filesDir, BEHAVIOR_LOG)
                val json = JSONObject().apply {
                    put("timestamp", event.timestamp)
                    put("eventType", event.eventType)
                }
                logFile.appendText(json.toString() + "\n")

                // 保持日志文件大小
                if (logFile.length() > 1024 * 1024) { // 1MB
                    val lines = logFile.readLines()
                    val recentLines = lines.takeLast(1000)
                    logFile.writeText(recentLines.joinToString("\n") + "\n")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to persist behavior event", e)
            }
        }
    }

    private fun formatTimestamp(timestamp: Long): String {
        return SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(timestamp))
    }

    data class Recommendation(
        val type: String,
        val title: String,
        val description: String,
        val priority: Int
    )
}
