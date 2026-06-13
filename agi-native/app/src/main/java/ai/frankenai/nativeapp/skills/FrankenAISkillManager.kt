package ai.frankenai.nativeapp.skills

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class Skill(
    val name: String,
    val identifier: String,
    val description: String,
    val category: String = "general",
    val version: String = "1.0.0",
    val author: String = "frankenAI",
    val content: String = "",
    val skillDir: File? = null,
    val isEnabled: Boolean = true,
    val tags: List<String> = emptyList(),
    val prerequisites: List<String> = emptyList()
)

data class SkillConfig(
    val templateVars: Boolean = true,
    val inlineShell: Boolean = false,
    val inlineShellTimeout: Int = 10,
    val skillDirs: List<String> = emptyList()
)

enum class SkillLoadLevel {
    LIST_ONLY,
    FULL_CONTENT,
    SPECIFIC_FILE
}

interface SkillManager {
    suspend fun listSkills(): List<Skill>
    suspend fun loadSkill(identifier: String, level: SkillLoadLevel = SkillLoadLevel.FULL_CONTENT): Skill?
    suspend fun loadSkillFile(identifier: String, filePath: String): String?
    suspend fun installSkill(skillPackage: File): Boolean
    suspend fun uninstallSkill(identifier: String): Boolean
    suspend fun enableSkill(identifier: String): Boolean
    suspend fun disableSkill(identifier: String): Boolean
    fun getSkillDirs(): List<File>
    fun getConfig(): SkillConfig
}

class FrankenAISkillManager(private val context: Context) : SkillManager {
    
    companion object {
        private const val TAG = "FrankenAISkillManager"
        private const val SKILLS_DIR_NAME = "skills"
        private const val SKILL_FILE_NAME = "SKILL.md"
    }
    
    private val skillsDir: File
        get() {
            val dir = File(context.filesDir, SKILLS_DIR_NAME)
            if (!dir.exists()) {
                dir.mkdirs()
            }
            return dir
        }
    
    private val bundledSkillsDir: File
        get() {
            val dir = File(context.filesDir, "bundled_skills")
            if (!dir.exists()) {
                dir.mkdirs()
            }
            return dir
        }
    
    private val skillCache = mutableMapOf<String, Skill>()
    private var config = SkillConfig()
    
    override fun getSkillDirs(): List<File> {
        return listOf(skillsDir, bundledSkillsDir) + 
            config.skillDirs.map { File(it) }.filter { it.exists() }
    }
    
    override fun getConfig(): SkillConfig {
        return config
    }
    
    override suspend fun listSkills(): List<Skill> = withContext(Dispatchers.IO) {
        val skills = mutableListOf<Skill>()
        
        for (dir in getSkillDirs()) {
            if (!dir.exists()) continue
            
            dir.listFiles()?.forEach { skillDir ->
                if (skillDir.isDirectory) {
                    val skillFile = File(skillDir, SKILL_FILE_NAME)
                    if (skillFile.exists()) {
                        try {
                            val skill = parseSkillMetadata(skillFile, skillDir)
                            skills.add(skill)
                            skillCache[skill.identifier] = skill
                        } catch (e: Exception) {
                            Log.e(TAG, "Failed to parse skill in ${skillDir.name}", e)
                        }
                    }
                }
            }
        }
        
        skills.sortedBy { it.name }
    }
    
    override suspend fun loadSkill(identifier: String, level: SkillLoadLevel): Skill? = withContext(Dispatchers.IO) {
        val cached = skillCache[identifier]
        if (cached != null && level == SkillLoadLevel.LIST_ONLY) {
            return@withContext cached
        }
        
        for (dir in getSkillDirs()) {
            val skillDir = File(dir, identifier)
            val skillFile = File(skillDir, SKILL_FILE_NAME)
            
            if (skillFile.exists()) {
                return@withContext try {
                    val content = skillFile.readText()
                    val skill = parseSkillMetadata(skillFile, skillDir).copy(
                        content = if (level == SkillLoadLevel.FULL_CONTENT) content else ""
                    )
                    skillCache[identifier] = skill
                    skill
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to load skill $identifier", e)
                    null
                }
            }
        }
        
        null
    }
    
    override suspend fun loadSkillFile(identifier: String, filePath: String): String? = withContext(Dispatchers.IO) {
        for (dir in getSkillDirs()) {
            val skillDir = File(dir, identifier)
            val targetFile = File(skillDir, filePath)
            
            if (targetFile.exists() && targetFile.isFile) {
                return@withContext try {
                    targetFile.readText()
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to read skill file $identifier/$filePath", e)
                    null
                }
            }
        }
        
        null
    }
    
    override suspend fun installSkill(skillPackage: File): Boolean = withContext(Dispatchers.IO) {
        try {
            val skillName = skillPackage.nameWithoutExtension
            val targetDir = File(skillsDir, skillName)
            
            if (targetDir.exists()) {
                Log.w(TAG, "Skill $skillName already installed")
                return@withContext false
            }
            
            skillPackage.copyRecursively(targetDir)
            skillCache.clear()
            Log.i(TAG, "Skill $skillName installed successfully")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to install skill", e)
            false
        }
    }
    
    override suspend fun uninstallSkill(identifier: String): Boolean = withContext(Dispatchers.IO) {
        try {
            for (dir in getSkillDirs()) {
                val skillDir = File(dir, identifier)
                if (skillDir.exists()) {
                    skillDir.deleteRecursively()
                    skillCache.remove(identifier)
                    Log.i(TAG, "Skill $identifier uninstalled")
                    return@withContext true
                }
            }
            false
        } catch (e: Exception) {
            Log.e(TAG, "Failed to uninstall skill $identifier", e)
            false
        }
    }
    
    override suspend fun enableSkill(identifier: String): Boolean = withContext(Dispatchers.IO) {
        val skill = skillCache[identifier] ?: loadSkill(identifier) ?: return@withContext false
        skillCache[identifier] = skill.copy(isEnabled = true)
        true
    }
    
    override suspend fun disableSkill(identifier: String): Boolean = withContext(Dispatchers.IO) {
        val skill = skillCache[identifier] ?: loadSkill(identifier) ?: return@withContext false
        skillCache[identifier] = skill.copy(isEnabled = false)
        true
    }
    
    private fun parseSkillMetadata(skillFile: File, skillDir: File): Skill {
        val content = skillFile.readText()
        val frontmatter = extractFrontmatter(content)
        val contentWithoutFrontmatter = removeFrontmatter(content)
        
        return Skill(
            name = frontmatter["title"] ?: skillDir.name,
            identifier = skillDir.name,
            description = frontmatter["description"] ?: "",
            category = frontmatter["category"] ?: "general",
            version = frontmatter["version"] ?: "1.0.0",
            author = frontmatter["author"] ?: "frankenAI",
            content = contentWithoutFrontmatter,
            skillDir = skillDir,
            isEnabled = true,
            tags = parseTags(frontmatter["tags"]),
            prerequisites = parsePrerequisites(frontmatter["prerequisites"])
        )
    }
    
    private fun extractFrontmatter(content: String): Map<String, String> {
        val frontmatterRegex = Regex("^---\\s*\\n([\\s\\S]*?)\\n---")
        val match = frontmatterRegex.find(content)
        
        if (match != null) {
            val frontmatterText = match.groupValues[1]
            return frontmatterText.split("\n")
                .mapNotNull { line ->
                    val parts = line.split(":", limit = 2)
                    if (parts.size == 2) {
                        parts[0].trim() to parts[1].trim().removeSurrounding("\"")
                    } else null
                }
                .toMap()
        }
        
        return emptyMap()
    }
    
    private fun removeFrontmatter(content: String): String {
        val frontmatterRegex = Regex("^---\\s*\\n[\\s\\S]*?\\n---\\s*\\n?")
        return frontmatterRegex.replace(content, "").trim()
    }
    
    private fun parseTags(tagsString: String?): List<String> {
        if (tagsString.isNullOrBlank()) return emptyList()
        return tagsString.split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() }
    }
    
    private fun parsePrerequisites(prereqString: String?): List<String> {
        if (prereqString.isNullOrBlank()) return emptyList()
        return prereqString.split(",")
            .map { it.trim() }
            .filter { it.isNotBlank() }
    }
}
