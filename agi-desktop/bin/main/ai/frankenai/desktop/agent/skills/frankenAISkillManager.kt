package ai.frankenai.desktop.agent.skills

import ai.frankenai.desktop.util.RuntimeLogger
import java.io.File

class frankenAISkillManager(private val skillsDir: File) {

    companion object {
        private const val TAG = "frankenAISkillManager"
        private const val SKILL_FILE_NAME = "SKILL.md"
    }

    private var skills = mutableListOf<SkillInfo>()

    init {
        skillsDir.mkdirs()
    }

    fun scanAndLoad() {
        skills.clear()
        val loaded = SkillLoader.loadAllSkills(skillsDir)
        skills.addAll(loaded)
        for (skill in loaded.filter { it.isEnabled && it.compatibility == SkillCompatibility.FULL }) {
            SkillLoader.registerSkillTools(skill)
        }
        RuntimeLogger.i(TAG, "Scanned and loaded ${skills.size} skills")
    }

    fun listSkills(): List<SkillInfo> = skills.toList()

    fun getSkill(identifier: String): SkillInfo? = skills.find { it.manifest.id == identifier || it.manifest.name == identifier }

    fun loadSkillContent(identifier: String): String? {
        val skill = getSkill(identifier) ?: return null
        val skillMd = File(skill.dir, SKILL_FILE_NAME)
        return if (skillMd.exists()) skillMd.readText() else skill.manifest.skillContent
    }

    fun loadSkillFile(identifier: String, filePath: String): String? {
        val skill = getSkill(identifier) ?: return null
        val file = File(skill.dir, filePath)
        return if (file.exists() && file.isFile) file.readText() else null
    }

    suspend fun installFromGitHub(repoUrl: String): SkillDownloadResult {
        val result = SkillInstaller.installFromGitHub(repoUrl, skillsDir)
        if (result.success) {
            scanAndLoad()
        }
        return result
    }

    fun uninstall(identifier: String): Boolean {
        val skill = getSkill(identifier) ?: return false
        val result = SkillInstaller.uninstall(skill.manifest.id, skillsDir)
        if (result) {
            skills.remove(skill)
        }
        return result
    }

    fun enableSkill(identifier: String): Boolean {
        val skill = getSkill(identifier) ?: return false
        SkillInstaller.enableSkill(skill.manifest.id, skillsDir)
        val index = skills.indexOf(skill)
        if (index >= 0) {
            skills[index] = skill.copy(isEnabled = true)
            SkillLoader.registerSkillTools(skills[index])
        }
        return true
    }

    fun disableSkill(identifier: String): Boolean {
        val skill = getSkill(identifier) ?: return false
        SkillInstaller.disableSkill(skill.manifest.id, skillsDir)
        val index = skills.indexOf(skill)
        if (index >= 0) {
            skills[index] = skill.copy(isEnabled = false)
            SkillLoader.unloadSkill(skill.manifest.id)
        }
        return true
    }

    fun getSkillDirs(): List<File> = skills.map { it.dir }

    fun getEnabledSkills(): List<SkillInfo> = skills.filter { it.isEnabled }

    fun getSkillCount(): Int = skills.size

    fun getEnabledCount(): Int = skills.count { it.isEnabled }

    fun createSkillFromTemplate(name: String, description: String, content: String): Boolean {
        val skillId = name.lowercase().replace(" ", "_")
        val skillDir = File(skillsDir, skillId)
        if (skillDir.exists()) return false
        skillDir.mkdirs()

        val skillMd = File(skillDir, SKILL_FILE_NAME)
        skillMd.writeText("""
# $name

## Description
$description

## Usage
$content

## Tools
No tools defined yet.
""".trimIndent())

        scanAndLoad()
        return true
    }
}
