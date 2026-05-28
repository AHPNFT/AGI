package ai.frankenai.desktop.agent.skills

import ai.frankenai.desktop.util.RuntimeLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class SkillDownloadResult(
    val success: Boolean,
    val skillId: String,
    val message: String,
    val compatibility: SkillCompatibility = SkillCompatibility.FULL
)

object SkillInstaller {

    private const val TAG = "SkillInstaller"

    suspend fun installFromGitHub(repoUrl: String, skillsDir: File): SkillDownloadResult = withContext(Dispatchers.IO) {
        try {
            val normalizedUrl = repoUrl.trimEnd('/')
            val branch = detectBranch(normalizedUrl)
            val rawBaseUrl = normalizedUrl
                .replace("github.com", "raw.githubusercontent.com")
                .replace("/tree/$branch", "/$branch")

            val baseUrl = if (rawBaseUrl.contains("/$branch/")) rawBaseUrl else "$rawBaseUrl/$branch"

            val skillId = normalizedUrl.substringAfterLast("/").removeSuffix(".git")

            val targetDir = File(skillsDir, skillId)
            if (targetDir.exists()) {
                return@withContext SkillDownloadResult(false, skillId, "Skill $skillId already installed")
            }

            targetDir.mkdirs()

            val skillMdContent = downloadTextFile("$baseUrl/SKILL.md") ?: downloadTextFile("$baseUrl/skill.md")
            if (skillMdContent != null) {
                File(targetDir, "SKILL.md").writeText(skillMdContent)
                RuntimeLogger.i(TAG, "Downloaded SKILL.md for $skillId")
            }

            val manifestContent = downloadTextFile("$baseUrl/skill.json")
            if (manifestContent != null) {
                File(targetDir, "skill.json").writeText(manifestContent)
                RuntimeLogger.i(TAG, "Downloaded skill.json for $skillId")
            }

            if (skillMdContent == null && manifestContent == null) {
                targetDir.deleteRecursively()
                return@withContext SkillDownloadResult(false, skillId, "No SKILL.md or skill.json found in repository")
            }

            val readmeContent = downloadTextFile("$baseUrl/README.md")
            if (readmeContent != null) {
                File(targetDir, "README.md").writeText(readmeContent)
            }

            RuntimeLogger.i(TAG, "Skill $skillId installed successfully")
            SkillDownloadResult(true, skillId, "Skill $skillId installed successfully")
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to install skill: ${e.message}")
            SkillDownloadResult(false, "", "Installation failed: ${e.message}")
        }
    }

    fun uninstall(skillId: String, skillsDir: File): Boolean {
        val dir = File(skillsDir, skillId)
        if (!dir.exists()) return false
        SkillLoader.unloadSkill(skillId)
        return dir.deleteRecursively()
    }

    fun enableSkill(skillId: String, skillsDir: File) {
        val enabledFile = File(skillsDir, "$skillId/.enabled")
        enabledFile.writeText("true")
    }

    fun disableSkill(skillId: String, skillsDir: File) {
        val enabledFile = File(skillsDir, "$skillId/.enabled")
        enabledFile.writeText("false")
    }

    private fun detectBranch(url: String): String {
        val branchMatch = Regex("/tree/([^/]+)").find(url)
        return branchMatch?.groupValues?.get(1) ?: "main"
    }

    private fun downloadTextFile(urlStr: String): String? {
        return try {
            val url = URL(urlStr)
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.connectTimeout = 10000
            conn.readTimeout = 15000
            conn.setRequestProperty("Accept", "text/plain")

            if (conn.responseCode != 200) {
                conn.disconnect()
                return null
            }

            val content = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            content
        } catch (_: Exception) {
            null
        }
    }
}
