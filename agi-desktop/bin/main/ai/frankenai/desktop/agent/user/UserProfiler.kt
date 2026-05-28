package ai.frankenai.desktop.agent.user

import ai.frankenai.desktop.util.RuntimeLogger
import java.io.File

object UserProfiler {

    private const val TAG = "UserProfiler"
    private lateinit var profileDir: File

    data class UserProfile(
        val id: String = "default",
        val name: String = "",
        val language: String = "en",
        val timezone: String = System.getProperty("user.timezone"),
        val interactionCount: Int = 0,
        val preferences: MutableMap<String, String> = mutableMapOf(),
        val interests: MutableList<String> = mutableListOf(),
        val toolUsage: MutableMap<String, Int> = mutableMapOf(),
        val communicationStyle: String = "balanced"
    )

    private var profile = UserProfile()

    fun init(workspaceDir: File) {
        profileDir = File(workspaceDir, "user_profile").also { it.mkdirs() }
        loadProfile()
    }

    fun getProfile(): UserProfile = profile

    fun recordInteraction(toolUsed: String? = null, topic: String? = null) {
        profile = profile.copy(interactionCount = profile.interactionCount + 1)
        if (toolUsed != null) {
            profile.toolUsage[toolUsed] = (profile.toolUsage[toolUsed] ?: 0) + 1
        }
        if (topic != null && topic.length > 2 && topic !in profile.interests) {
            profile.interests.add(topic)
            if (profile.interests.size > 50) profile.interests.removeAt(0)
        }
        if (profile.interactionCount % 10 == 0) saveProfile()
    }

    fun setPreference(key: String, value: String) {
        profile.preferences[key] = value
        saveProfile()
    }

    fun getPreference(key: String): String? = profile.preferences[key]

    fun setLanguage(lang: String) {
        profile = profile.copy(language = lang)
        saveProfile()
    }

    fun setName(name: String) {
        profile = profile.copy(name = name)
        saveProfile()
    }

    fun setCommunicationStyle(style: String) {
        profile = profile.copy(communicationStyle = style)
        saveProfile()
    }

    fun getTopTools(limit: Int = 5): List<Pair<String, Int>> {
        return profile.toolUsage.entries.sortedByDescending { it.value }.take(limit).map { it.key to it.value }
    }

    fun getTopInterests(limit: Int = 10): List<String> {
        return profile.interests.takeLast(limit)
    }

    fun buildProfileSummary(): String {
        val sb = StringBuilder()
        sb.appendLine("User Profile:")
        if (profile.name.isNotEmpty()) sb.appendLine("- Name: ${profile.name}")
        sb.appendLine("- Language: ${profile.language}")
        sb.appendLine("- Timezone: ${profile.timezone}")
        sb.appendLine("- Interactions: ${profile.interactionCount}")
        sb.appendLine("- Style: ${profile.communicationStyle}")
        if (profile.interests.isNotEmpty()) {
            sb.appendLine("- Interests: ${profile.interests.takeLast(5).joinToString(", ")}")
        }
        val topTools = getTopTools(3)
        if (topTools.isNotEmpty()) {
            sb.appendLine("- Top tools: ${topTools.joinToString(", ") { "${it.first}(${it.second})" }}")
        }
        return sb.toString().trim()
    }

    private fun saveProfile() {
        try {
            val file = File(profileDir, "profile.json")
            val json = buildString {
                appendLine("{")
                appendLine("  \"id\": \"${profile.id}\",")
                appendLine("  \"name\": \"${escapeJson(profile.name)}\",")
                appendLine("  \"language\": \"${profile.language}\",")
                appendLine("  \"timezone\": \"${profile.timezone}\",")
                appendLine("  \"interactionCount\": ${profile.interactionCount},")
                appendLine("  \"communicationStyle\": \"${profile.communicationStyle}\",")
                append("  \"preferences\": {")
                append(profile.preferences.entries.joinToString(",") { "\"${escapeJson(it.key)}\":\"${escapeJson(it.value)}\"" })
                appendLine("},")
                append("  \"interests\": [")
                append(profile.interests.joinToString(",") { "\"${escapeJson(it)}\"" })
                appendLine("],")
                append("  \"toolUsage\": {")
                append(profile.toolUsage.entries.joinToString(",") { "\"${escapeJson(it.key)}\":${it.value}" })
                appendLine("}")
                appendLine("}")
            }
            file.writeText(json)
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to save profile: ${e.message}")
        }
    }

    private fun loadProfile() {
        val file = File(profileDir, "profile.json")
        if (!file.exists()) return
        try {
            val content = file.readText()
            val nameMatch = Regex("""\"name\"\s*:\s*\"((?:[^\"\\]|\\.)*)\"""").find(content)?.groupValues?.get(1) ?: ""
            val langMatch = Regex("""\"language\"\s*:\s*\"([^\"]+)\"""").find(content)?.groupValues?.get(1) ?: "en"
            val tzMatch = Regex("""\"timezone\"\s*:\s*\"([^\"]+)\"""").find(content)?.groupValues?.get(1) ?: ""
            val countMatch = Regex("""\"interactionCount\"\s*:\s*(\d+)""").find(content)?.groupValues?.get(1)?.toInt() ?: 0
            val styleMatch = Regex("""\"communicationStyle\"\s*:\s*\"([^\"]+)\"""").find(content)?.groupValues?.get(1) ?: "balanced"

            val prefs = mutableMapOf<String, String>()
            val prefsMatch = Regex("""\"preferences\"\s*:\s*\{(.*?)\}""").find(content)
            prefsMatch?.let { m ->
                Regex("""\"([^\"]+)\"\s*:\s*\"([^\"]+)\"""").findAll(m.groupValues[1]).forEach {
                    prefs[it.groupValues[1]] = it.groupValues[2]
                }
            }

            val interests = mutableListOf<String>()
            val interestsMatch = Regex("""\"interests\"\s*:\s*\[(.*?)\]""").find(content)
            interestsMatch?.let { m ->
                Regex("""\"([^\"]+)\"""").findAll(m.groupValues[1]).forEach {
                    interests.add(it.groupValues[1])
                }
            }

            val toolUsage = mutableMapOf<String, Int>()
            val toolsMatch = Regex("""\"toolUsage\"\s*:\s*\{(.*?)\}""").find(content)
            toolsMatch?.let { m ->
                Regex("""\"([^\"]+)\"\s*:\s*(\d+)""").findAll(m.groupValues[1]).forEach {
                    toolUsage[it.groupValues[1]] = it.groupValues[2].toInt()
                }
            }

            profile = UserProfile(
                name = nameMatch.replace("\\\"", "\""),
                language = langMatch,
                timezone = tzMatch,
                interactionCount = countMatch,
                preferences = prefs,
                interests = interests,
                toolUsage = toolUsage,
                communicationStyle = styleMatch
            )
            RuntimeLogger.i(TAG, "Loaded user profile: ${profile.name.ifEmpty { "anonymous" }}")
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to load profile: ${e.message}")
        }
    }

    private fun escapeJson(s: String): String = s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
}
