package ai.frankenai.nativeapp.agent

data class SkillPricing(
    val type: String = "free",
    val price: Double = 0.0
)

data class SkillToolDef(
    val name: String,
    val description: String = "",
    val handler: String = ""
)

data class SkillManifest(
    val id: String,
    val name: String,
    val description: String = "",
    val category: String = "general",
    val triggerKeywords: List<String> = emptyList(),
    val tools: List<SkillToolDef> = emptyList(),
    val pricing: SkillPricing = SkillPricing(),
    val author: String = ""
)
