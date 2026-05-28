package ai.frankenai.nativeapp.agent.skills

import ai.frankenai.nativeapp.util.RuntimeLogger
import ai.frankenai.nativeapp.util.WorkspaceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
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

    suspend fun installFromGitHub(repoUrl: String): SkillDownloadResult = withContext(Dispatchers.IO) {
        try {
            val normalizedUrl = repoUrl.trimEnd('/')
            val branch = detectBranch(normalizedUrl)
            val rawBaseUrl = normalizedUrl
                .replace("github.com", "raw.githubusercontent.com")
                .replace("/tree/$branch", "/$branch")

            val baseUrl = if (rawBaseUrl.contains("/$branch/")) {
                rawBaseUrl
            } else {
                "$rawBaseUrl/$branch"
            }

            val skillId = normalizedUrl.substringAfterLast("/").removeSuffix(".git")

            val skillsDir = WorkspaceManager.getSkillsDir() ?: return@withContext SkillDownloadResult(
                false, skillId, "Skills directory not available"
            )

            val targetDir = File(skillsDir, skillId)
            if (targetDir.exists()) {
                return@withContext SkillDownloadResult(false, skillId, "Skill $skillId already installed")
            }

            targetDir.mkdirs()

            val skillMdContent = downloadTextFile("$baseUrl/SKILL.md")
                ?: downloadTextFile("$baseUrl/skill.md")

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

            val loader = SkillLoader(skillsDir)
            val info = loader.loadSkillInfo(targetDir)

            if (info != null && info.compatibility == SkillCompatibility.NEEDS_CLOUD_API) {
                File(targetDir, "enabled").writeText("")
                return@withContext SkillDownloadResult(
                    true, skillId,
                    "Installed but requires cloud API: ${info.manifest.primaryEnv}",
                    SkillCompatibility.NEEDS_CLOUD_API
                )
            }

            if (info != null && info.hasHandler) {
                val handlerFiles = info.manifest.tools.mapNotNull { toolDef ->
                    if (toolDef.handler.isNotBlank()) toolDef.handler else null
                }.distinct()

                for (handlerFile in handlerFiles) {
                    val handlerContent = downloadTextFile("$baseUrl/$handlerFile")
                    if (handlerContent != null) {
                        val handlerTarget = File(targetDir, handlerFile)
                        handlerTarget.parentFile?.mkdirs()
                        handlerTarget.writeText(handlerContent)
                        RuntimeLogger.i(TAG, "Downloaded handler: $handlerFile")
                    }
                }
            }

            val additionalFiles = listOf("references", "scripts", "config.yaml", "config.json", "README.md", ".clawhubignore")
            for (extraFile in additionalFiles) {
                val content = downloadTextFile("$baseUrl/$extraFile")
                if (content != null) {
                    val target = File(targetDir, extraFile)
                    target.parentFile?.mkdirs()
                    target.writeText(content)
                }
            }

            File(targetDir, "enabled").writeText("")

            val compat = info?.compatibility ?: SkillCompatibility.FULL
            val compatMsg = when (compat) {
                SkillCompatibility.FULL -> "Ready to use"
                SkillCompatibility.NEEDS_TERMUX -> "Requires Termux for runtime"
                SkillCompatibility.NEEDS_CLOUD_API -> "Requires cloud API key"
                SkillCompatibility.INCOMPATIBLE -> "Incompatible"
            }

            RuntimeLogger.i(TAG, "Installed skill: $skillId ($compatMsg)")
            SkillDownloadResult(true, skillId, "Installed: $skillId - $compatMsg", compat)
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to install from GitHub: ${e.message}", e)
            SkillDownloadResult(false, "", "Install failed: ${e.message}")
        }
    }

    suspend fun installFromClawHub(skillSlug: String): SkillDownloadResult = withContext(Dispatchers.IO) {
        try {
            val apiUrl = "https://api.clawhub.com/v1/skills/$skillSlug"
            val conn = URL(apiUrl).openConnection() as HttpURLConnection
            conn.connectTimeout = 10000
            conn.readTimeout = 10000
            conn.setRequestProperty("Accept", "application/json")

            if (conn.responseCode != 200) {
                conn.disconnect()
                return@withContext SkillDownloadResult(false, skillSlug, "ClawHub API returned ${conn.responseCode}")
            }

            val response = conn.inputStream.bufferedReader().readText()
            conn.disconnect()

            val root = JSONObject(response)
            val repoUrl = root.optString("repository", root.optString("html_url", root.optString("url", "")))

            if (repoUrl.isNotBlank() && (repoUrl.contains("github.com") || repoUrl.contains("gitlab.com"))) {
                return@withContext installFromGitHub(repoUrl)
            }

            val name = root.optString("name", skillSlug)
            val description = root.optString("description", "")
            val version = root.optString("version", "1.0.0")

            val skillsDir = WorkspaceManager.getSkillsDir() ?: return@withContext SkillDownloadResult(
                false, skillSlug, "Skills directory not available"
            )

            val targetDir = File(skillsDir, skillSlug)
            if (targetDir.exists()) {
                return@withContext SkillDownloadResult(false, skillSlug, "Skill $skillSlug already installed")
            }

            targetDir.mkdirs()

            val skillJson = JSONObject().apply {
                put("id", skillSlug)
                put("name", name)
                put("description", description)
                put("version", version)
                put("author", root.optString("author", ""))
                put("emoji", root.optString("emoji", ""))
                put("homepage", root.optString("homepage", ""))
            }
            File(targetDir, "skill.json").writeText(skillJson.toString(2))
            File(targetDir, "enabled").writeText("")

            RuntimeLogger.i(TAG, "Installed skill from ClawHub: $skillSlug")
            SkillDownloadResult(true, skillSlug, "Installed: $name from ClawHub")
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to install from ClawHub: ${e.message}", e)
            SkillDownloadResult(false, skillSlug, "Install failed: ${e.message}")
        }
    }

    fun uninstallSkill(skillId: String): Boolean {
        val skillsDir = WorkspaceManager.getSkillsDir() ?: return false
        val skillDir = File(skillsDir, skillId)
        return if (skillDir.exists()) {
            skillDir.deleteRecursively()
            RuntimeLogger.i(TAG, "Uninstalled skill: $skillId")
            true
        } else {
            false
        }
    }

    private fun downloadTextFile(url: String): String? {
        return try {
            val conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = 5000
            conn.readTimeout = 5000
            conn.setRequestProperty("Accept", "text/plain, application/json, text/markdown")
            conn.instanceFollowRedirects = true
            if (conn.responseCode == 200) {
                val content = conn.inputStream.bufferedReader().readText()
                conn.disconnect()
                content
            } else {
                conn.disconnect()
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun detectBranch(url: String): String {
        return when {
            url.contains("/tree/main") -> "main"
            url.contains("/tree/master") -> "master"
            else -> "main"
        }
    }
}
