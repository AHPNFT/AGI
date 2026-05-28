package ai.frankenai.desktop.agent.skills

import ai.frankenai.desktop.llm.ToolDefinition
import ai.frankenai.desktop.llm.ToolEntry
import ai.frankenai.desktop.llm.ToolParam
import ai.frankenai.desktop.llm.ToolRegistry
import ai.frankenai.desktop.util.RuntimeLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

object SkillLoader {

    private const val TAG = "SkillLoader"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val loadedSkills = mutableMapOf<String, SkillInfo>()

    fun loadSkill(skillDir: File): SkillInfo? {
        try {
            val manifestFile = File(skillDir, "skill.json")
            val skillMdFile = File(skillDir, "SKILL.md")

            val manifest = if (manifestFile.exists()) {
                val content = manifestFile.readText()
                json.decodeFromString<SkillManifest>(content)
            } else if (skillMdFile.exists()) {
                parseSkillMd(skillMdFile, skillDir.name)
            } else {
                RuntimeLogger.w(TAG, "No skill.json or SKILL.md in ${skillDir.name}")
                return null
            }

            val hasHandler = manifest.handler.isNotEmpty() && File(skillDir, manifest.handler).exists()
            val hasSkillMd = skillMdFile.exists()
            val compatibility = checkCompatibility(manifest)
            val enabledFile = File(skillDir, ".enabled")
            val isEnabled = !enabledFile.exists() || enabledFile.readText().trim() != "false"

            val info = SkillInfo(
                manifest = manifest,
                dir = skillDir,
                isEnabled = isEnabled,
                compatibility = compatibility,
                hasHandler = hasHandler,
                hasSkillMd = hasSkillMd
            )

            loadedSkills[manifest.id] = info
            RuntimeLogger.i(TAG, "Loaded skill: ${manifest.id} v${manifest.version} [${manifest.tools.size} tools]")
            return info
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to load skill from ${skillDir.name}: ${e.message}")
            return null
        }
    }

    fun loadAllSkills(skillsDir: File): List<SkillInfo> {
        val skills = mutableListOf<SkillInfo>()
        if (!skillsDir.exists() || !skillsDir.isDirectory) return skills

        for (dir in skillsDir.listFiles { f -> f.isDirectory } ?: emptyArray()) {
            loadSkill(dir)?.let { skills.add(it) }
        }
        RuntimeLogger.i(TAG, "Loaded ${skills.size} skills from ${skillsDir.absolutePath}")
        return skills
    }

    fun registerSkillTools(skillInfo: SkillInfo) {
        for (toolDef in skillInfo.manifest.tools) {
            val params = toolDef.parameters.map { (name, param) ->
                name to ToolParam(
                    type = param.type,
                    description = param.description,
                    required = param.required,
                    enum = param.enum
                )
            }.toMap()

            val tool = ToolDefinition(
                name = toolDef.name,
                description = toolDef.description,
                parameters = params
            )

            val entry = ToolEntry(
                name = toolDef.name,
                toolset = "skill-${skillInfo.manifest.id}",
                schema = tool,
                handler = { args ->
                    kotlinx.coroutines.runBlocking {
                        executeSkillTool(skillInfo, toolDef, args)
                    }
                }
            )
            ToolRegistry.registerEntry(entry)
        }
    }

    private suspend fun executeSkillTool(
        skillInfo: SkillInfo,
        toolDef: SkillToolDefinition,
        args: Map<String, String>
    ): String {
        return withContext(Dispatchers.IO) {
            try {
                val handler = toolDef.handler.ifEmpty { skillInfo.manifest.handler }
                if (handler.isEmpty()) {
                    val skillContent = skillInfo.manifest.skillContent.ifEmpty {
                        val skillMd = File(skillInfo.dir, "SKILL.md")
                        if (skillMd.exists()) skillMd.readText() else "No skill content available"
                    }
                    return@withContext "Skill: ${skillInfo.manifest.name}\nContent: ${skillContent.take(2000)}"
                }

                val handlerFile = File(skillInfo.dir, handler)
                if (!handlerFile.exists()) {
                    return@withContext "Error: Handler file not found: $handler"
                }

                val argsJson = kotlinx.serialization.json.Json.encodeToString(
                    kotlinx.serialization.serializer<Map<String, String>>(), args
                )

                val processBuilder = ProcessBuilder(handlerFile.absolutePath, argsJson)
                    .directory(skillInfo.dir)
                    .redirectErrorStream(true)
                val process = processBuilder.start()
                val output = process.inputStream.bufferedReader().readText()
                process.waitFor()

                if (process.exitValue() != 0) {
                    "Skill execution failed (exit ${process.exitValue()}): ${output.take(500)}"
                } else {
                    output.take(5000)
                }
            } catch (e: Exception) {
                "Skill execution error: ${e.message}"
            }
        }
    }

    private fun parseSkillMd(file: File, fallbackId: String): SkillManifest {
        val content = file.readText()
        val nameMatch = Regex("""(?i)^#\s+(.+)$""", RegexOption.MULTILINE).find(content)?.groupValues?.get(1) ?: fallbackId
        val descMatch = Regex("""(?i)^##\s+Description\s*\n(.+?)(?=\n##|\Z)""", RegexOption.MULTILINE).find(content)?.groupValues?.get(1)?.trim() ?: ""

        return SkillManifest(
            id = fallbackId.lowercase().replace(" ", "_"),
            name = nameMatch.trim(),
            description = descMatch,
            skillContent = content,
            skillType = "tool"
        )
    }

    private fun checkCompatibility(manifest: SkillManifest): SkillCompatibility {
        for (bin in manifest.requiresBins) {
            try {
                val proc = ProcessBuilder("which", bin).start()
                proc.waitFor()
                if (proc.exitValue() != 0) return SkillCompatibility.NEEDS_DEPENDENCIES
            } catch (_: Exception) {
                return SkillCompatibility.NEEDS_DEPENDENCIES
            }
        }
        return SkillCompatibility.FULL
    }

    fun getLoadedSkills(): Map<String, SkillInfo> = loadedSkills.toMap()

    fun unloadSkill(skillId: String) {
        val info = loadedSkills.remove(skillId) ?: return
        for (toolDef in info.manifest.tools) {
            ToolRegistry.deregister(toolDef.name)
        }
    }
}
