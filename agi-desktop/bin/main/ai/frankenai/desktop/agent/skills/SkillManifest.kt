package ai.frankenai.desktop.agent.skills

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class SkillManifest(
    val id: String,
    val name: String,
    val version: String = "1.0.0",
    val description: String = "",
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
    NEEDS_DEPENDENCIES,
    INCOMPATIBLE
}

data class SkillInfo(
    val manifest: SkillManifest,
    val dir: File,
    val isEnabled: Boolean,
    val compatibility: SkillCompatibility,
    val hasHandler: Boolean,
    val hasSkillMd: Boolean
)
