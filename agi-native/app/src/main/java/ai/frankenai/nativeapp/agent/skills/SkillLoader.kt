package ai.frankenai.nativeapp.agent.skills

import ai.frankenai.nativeapp.llm.ToolDefinition
import ai.frankenai.nativeapp.llm.ToolEntry
import ai.frankenai.nativeapp.llm.ToolParam
import ai.frankenai.nativeapp.llm.ToolRegistry
import ai.frankenai.nativeapp.util.RuntimeLogger
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class SkillManifest(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val author: String = "",
    val tools: List<SkillToolDefinition> = emptyList(),
    val handler: String = "",
    val dependencies: List<String> = emptyList(),
    val requiresEnv: List<String> = emptyList(),
    val requiresBins: List<String> = emptyList(),
    val primaryEnv: String = "",
    val emoji: String = "",
    val homepage: String = "",
    val skillType: String = "tool",
    val skillContent: String = ""
)

@Serializable
data class SkillToolDefinition(
    val name: String,
    val description: String,
    val parameters: Map<String, SkillParameter> = emptyMap(),
    val handler: String = "",
    val permission: String = "auto_allow"
)

@Serializable
data class SkillParameter(
    val type: String = "string",
    val description: String = "",
    val required: Boolean = true,
    val enum: List<String>? = null
)

enum class SkillCompatibility {
    FULL,
    NEEDS_TERMUX,
    NEEDS_CLOUD_API,
    INCOMPATIBLE
}

data class SkillInfo(
    val manifest: SkillManifest,
    val dir: File,
    val isEnabled: Boolean,
    val compatibility: SkillCompatibility,
    val hasHandler: Boolean,
    val isInstructionOnly: Boolean
)

class SkillLoader(private val skillsDir: File) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        prettyPrint = true
    }

    fun loadAllSkills(): List<ToolEntry> {
        val loadedTools = mutableListOf<ToolEntry>()

        if (!skillsDir.exists()) {
            RuntimeLogger.i(TAG, "Skills directory does not exist: ${skillsDir.absolutePath}")
            return loadedTools
        }

        val skillDirs = skillsDir.listFiles()?.filter { it.isDirectory } ?: emptyList()
        RuntimeLogger.i(TAG, "Found ${skillDirs.size} skill directories")

        for (skillDir in skillDirs) {
            try {
                val info = loadSkillInfo(skillDir) ?: continue
                if (!info.isEnabled) continue

                if (info.isInstructionOnly) {
                    RuntimeLogger.i(TAG, "Loading instruction skill: ${info.manifest.name}")
                    continue
                }

                if (!info.hasHandler) continue

                RuntimeLogger.i(TAG, "Loading tool skill: ${info.manifest.name} v${info.manifest.version}")

                for (toolDef in info.manifest.tools) {
                    val handlerPath = File(skillDir, toolDef.handler)
                    if (!handlerPath.exists()) continue

                    val toolSchema = ToolDefinition(
                        name = toolDef.name,
                        description = toolDef.description,
                        parameters = toolDef.parameters.mapValues { (_, param) ->
                            ToolParam(
                                type = param.type,
                                description = param.description,
                                required = param.required,
                                enum = param.enum
                            )
                        }
                    )

                    val handler: (Map<String, String>) -> String = { args -> executeSkillHandler(handlerPath, args) }

                    val entry = ToolEntry(
                        name = toolDef.name,
                        toolset = "skill-${info.manifest.id}",
                        schema = toolSchema,
                        handler = handler,
                        checkFn = { true },
                        description = toolDef.description,
                        emoji = "\uD83D\uDD27"
                    )

                    ToolRegistry.registerEntry(entry)
                    loadedTools.add(entry)
                    RuntimeLogger.i(TAG, "Registered tool: ${toolDef.name} from skill ${info.manifest.name}")
                }
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "Failed to load skill from ${skillDir.name}: ${e.message}", e)
            }
        }

        RuntimeLogger.i(TAG, "Loaded ${loadedTools.size} tools from skills")
        return loadedTools
    }

    fun loadSkillInfo(skillDir: File): SkillInfo? {
        val skillMdFile = File(skillDir, "SKILL.md")
        val skillMdLowerFile = File(skillDir, "skill.md")
        val manifestFile = File(skillDir, "skill.json")
        val enabledFile = File(skillDir, "enabled")

        val isEnabled = enabledFile.exists()

        if (skillMdFile.exists() || skillMdLowerFile.exists()) {
            val mdFile = if (skillMdFile.exists()) skillMdFile else skillMdLowerFile
            val manifest = parseSkillMd(mdFile, skillDir) ?: return null
            val compat = checkCompatibility(manifest)
            val hasHandler = manifest.tools.any { it.handler.isNotBlank() && File(skillDir, it.handler).exists() }
            return SkillInfo(
                manifest = manifest,
                dir = skillDir,
                isEnabled = isEnabled,
                compatibility = compat,
                hasHandler = hasHandler,
                isInstructionOnly = !hasHandler
            )
        }

        if (manifestFile.exists()) {
            val manifest = try {
                json.decodeFromString<SkillManifest>(manifestFile.readText())
            } catch (e: Exception) {
                RuntimeLogger.w(TAG, "Failed to parse skill.json in ${skillDir.name}")
                return null
            }
            val compat = checkCompatibility(manifest)
            val hasHandler = manifest.tools.any { it.handler.isNotBlank() && File(skillDir, it.handler).exists() }
            return SkillInfo(
                manifest = manifest,
                dir = skillDir,
                isEnabled = isEnabled,
                compatibility = compat,
                hasHandler = hasHandler,
                isInstructionOnly = !hasHandler && manifest.skillContent.isNotBlank()
            )
        }

        return null
    }

    private fun parseSkillMd(mdFile: File, skillDir: File): SkillManifest? {
        return try {
            val content = mdFile.readText()
            val frontmatterRegex = Regex("^---\\s*\\n([\\s\\S]*?)\\n---")
            val match = frontmatterRegex.find(content) ?: return null
            val frontmatter = match.groupValues[1]
            val bodyContent = content.substring(match.range.last + 1).trim()

            var name = skillDir.name
            var description = ""
            var version = "1.0.0"
            var author = ""
            var emoji = ""
            var homepage = ""
            val requiresEnv = mutableListOf<String>()
            val requiresBins = mutableListOf<String>()
            var primaryEnv = ""

            for (line in frontmatter.split("\n")) {
                val trimmed = line.trim()
                if (trimmed.contains(":")) {
                    val key = trimmed.substringBefore(":").trim()
                    val value = trimmed.substringAfter(":").trim().removeSurrounding("\"")
                    when (key) {
                        "name" -> name = value
                        "description" -> description = value
                        "version" -> version = value
                        "author" -> author = value
                        "emoji" -> emoji = value
                        "homepage" -> homepage = value
                        "primaryEnv" -> primaryEnv = value
                    }
                }
                if (trimmed.startsWith("- ") && frontmatter.indexOf(trimmed) > frontmatter.lastIndexOf("env:")) {
                    if (frontmatter.indexOf(trimmed) > frontmatter.lastIndexOf("bins:")) {
                        requiresEnv.add(trimmed.removePrefix("- ").trim())
                    } else {
                        requiresBins.add(trimmed.removePrefix("- ").trim())
                    }
                }
            }

            val envSection = frontmatter.substringAfter("env:", "").substringBefore("bins:")
            for (envLine in envSection.split("\n")) {
                val envVal = envLine.trim().removePrefix("- ").trim()
                if (envVal.isNotBlank() && envVal != envSection.trim()) {
                    requiresEnv.add(envVal)
                }
            }

            val binsSection = frontmatter.substringAfter("bins:", "").substringBefore("primaryEnv:")
            for (binLine in binsSection.split("\n")) {
                val binVal = binLine.trim().removePrefix("- ").trim()
                if (binVal.isNotBlank() && binVal != binsSection.trim()) {
                    requiresBins.add(binVal)
                }
            }

            SkillManifest(
                id = skillDir.name,
                name = name,
                version = version,
                description = description,
                author = author,
                emoji = emoji,
                homepage = homepage,
                requiresEnv = requiresEnv.distinct(),
                requiresBins = requiresBins.distinct(),
                primaryEnv = primaryEnv,
                skillType = "instruction",
                skillContent = bodyContent
            )
        } catch (e: Exception) {
            RuntimeLogger.w(TAG, "Failed to parse SKILL.md in ${skillDir.name}: ${e.message}")
            null
        }
    }

    fun checkCompatibility(manifest: SkillManifest): SkillCompatibility {
        val cloudApiPatterns = listOf("API_KEY", "API_SECRET", "ACCESS_TOKEN", "API_TOKEN", "_KEY", "_SECRET", "_TOKEN")
        val cloudApiEnv = manifest.requiresEnv.filter { env ->
            cloudApiPatterns.any { pattern -> env.uppercase().contains(pattern) }
        }

        if (cloudApiEnv.isNotEmpty() && manifest.primaryEnv.isNotBlank()) {
            return SkillCompatibility.NEEDS_CLOUD_API
        }

        val needsPython = manifest.requiresBins.any { it == "python3" || it == "python" }
        val needsNode = manifest.requiresBins.any { it == "node" || it == "nodejs" }

        if (needsPython || needsNode) {
            return SkillCompatibility.NEEDS_TERMUX
        }

        val needsUnsupported = manifest.requiresBins.filter {
            it != "sh" && it != "bash" && it != "curl" && it != "jq" && it != "sed" && it != "awk" && it != "grep"
        }
        if (needsUnsupported.isNotEmpty() && manifest.requiresBins.isNotEmpty()) {
            return SkillCompatibility.NEEDS_TERMUX
        }

        return SkillCompatibility.FULL
    }

    fun getAllSkillInfos(): List<SkillInfo> {
        val infos = mutableListOf<SkillInfo>()
        if (!skillsDir.exists()) return infos

        val skillDirs = skillsDir.listFiles()?.filter { it.isDirectory } ?: emptyList()
        for (skillDir in skillDirs) {
            val info = loadSkillInfo(skillDir)
            if (info != null) {
                infos.add(info)
            }
        }
        return infos
    }

    fun getInstructionSkillsContent(): String {
        val infos = getAllSkillInfos().filter { it.isEnabled && it.isInstructionOnly && it.compatibility != SkillCompatibility.NEEDS_CLOUD_API }
        if (infos.isEmpty()) return ""

        val sb = StringBuilder("\n\n## Active Skills Instructions\n")
        for (info in infos) {
            sb.append("\n### ${info.manifest.emoji} ${info.manifest.name}\n")
            sb.append("${info.manifest.description}\n\n")
            if (info.manifest.skillContent.isNotBlank()) {
                sb.append("${info.manifest.skillContent.take(2000)}\n")
            }
        }
        return sb.toString()
    }

    private fun executeSkillHandler(handlerFile: File, args: Map<String, String>): String {
        return try {
            val extension = handlerFile.extension.lowercase()
            when (extension) {
                "sh" -> {
                    val pb = ProcessBuilder("sh", handlerFile.absolutePath)
                        .directory(handlerFile.parentFile)
                        .redirectErrorStream(true)
                    args.forEach { (key, value) -> pb.environment()[key] = value }
                    val process = pb.start()
                    process.waitFor()
                    val output = process.inputStream.bufferedReader().readText()
                    if (process.exitValue() == 0) output else "Error: $output"
                }
                "py" -> {
                    val pythonBin = findBinary("python3") ?: findBinary("python") ?: return """{"error":"Python not found. Install Termux."}"""
                    val pb = ProcessBuilder(pythonBin, handlerFile.absolutePath)
                        .directory(handlerFile.parentFile)
                        .redirectErrorStream(true)
                    args.forEach { (key, value) -> pb.environment()[key] = value }
                    val process = pb.start()
                    process.waitFor()
                    val output = process.inputStream.bufferedReader().readText()
                    if (process.exitValue() == 0) output else "Error: $output"
                }
                "js" -> {
                    val nodeBin = findBinary("node") ?: return """{"error":"Node.js not found. Install Termux."}"""
                    val pb = ProcessBuilder(nodeBin, handlerFile.absolutePath)
                        .directory(handlerFile.parentFile)
                        .redirectErrorStream(true)
                    args.forEach { (key, value) -> pb.environment()[key] = value }
                    val process = pb.start()
                    process.waitFor()
                    val output = process.inputStream.bufferedReader().readText()
                    if (process.exitValue() == 0) output else "Error: $output"
                }
                else -> """{"error":"Unsupported handler type: $extension"}"""
            }
        } catch (e: Exception) {
            """{"error":"Handler execution failed: ${e.message}"}"""
        }
    }

    private fun findBinary(name: String): String? {
        val paths = listOf("/system/bin", "/system/xbin", "/data/data/com.termux/files/usr/bin")
        for (dir in paths) {
            val file = File(dir, name)
            if (file.exists() && file.canExecute()) return file.absolutePath
        }
        return try {
            val process = ProcessBuilder("which", name).redirectErrorStream(true).start()
            process.waitFor()
            val result = process.inputStream.bufferedReader().readText().trim()
            if (result.isNotBlank() && File(result).exists()) result else null
        } catch (_: Exception) { null }
    }

    fun getSkillManifest(skillId: String): SkillManifest? {
        val skillDir = File(skillsDir, skillId)
        val info = loadSkillInfo(skillDir) ?: return null
        return info.manifest
    }

    fun listInstalledSkills(): List<SkillManifest> {
        return getAllSkillInfos().map { it.manifest }
    }

    companion object {
        private const val TAG = "SkillLoader"
    }
}
