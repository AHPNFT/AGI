package ai.frankenai.desktop.agent.memory

import ai.frankenai.desktop.util.RuntimeLogger
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.PreparedStatement
import java.sql.ResultSet

class HermesMemoryEngine(private val memoryDir: File) : MemoryProvider {

    private val dbFile = File(memoryDir, "hermes_memory.db")
    private var connection: Connection? = null

    init {
        memoryDir.mkdirs()
        initDatabase()
    }

    private fun initDatabase() {
        try {
            Class.forName("org.sqlite.JDBC")
            connection = DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}")
            connection?.createStatement()?.use { stmt ->
                stmt.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS memories (
                        id TEXT PRIMARY KEY,
                        content TEXT NOT NULL,
                        category TEXT DEFAULT 'general',
                        tags TEXT DEFAULT '',
                        timestamp INTEGER DEFAULT 0,
                        importance INTEGER DEFAULT 5,
                        access_count INTEGER DEFAULT 0,
                        last_accessed INTEGER DEFAULT 0,
                        embedding_hint TEXT DEFAULT ''
                    )
                """)
                stmt.executeUpdate("CREATE INDEX IF NOT EXISTS idx_category ON memories(category)")
                stmt.executeUpdate("CREATE INDEX IF NOT EXISTS idx_timestamp ON memories(timestamp)")
                stmt.executeUpdate("CREATE INDEX IF NOT EXISTS idx_importance ON memories(importance)")
            }
            RuntimeLogger.i(TAG, "Hermes memory database initialized")
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to init Hermes memory DB: ${e.message}")
        }
    }

    override fun save(entry: MemoryEntry): Boolean {
        try {
            val conn = connection ?: return false
            val ps = conn.prepareStatement("""
                INSERT OR REPLACE INTO memories (id, content, category, tags, timestamp, importance, access_count, last_accessed)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            """)
            ps.setString(1, entry.id)
            ps.setString(2, entry.content)
            ps.setString(3, entry.category)
            ps.setString(4, entry.tags.joinToString(","))
            ps.setLong(5, entry.timestamp)
            ps.setInt(6, entry.importance)
            ps.setInt(7, entry.accessCount)
            ps.setLong(8, entry.lastAccessed)
            ps.executeUpdate()
            RuntimeLogger.i(TAG, "Hermes memory saved: ${entry.id}")
            return true
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to save Hermes memory: ${e.message}")
            return false
        }
    }

    override fun recall(query: String, limit: Int): List<MemoryEntry> {
        try {
            val conn = connection ?: return emptyList()
            val queryLower = "%${query.lowercase()}%"
            val ps = conn.prepareStatement("""
                SELECT * FROM memories 
                WHERE LOWER(content) LIKE ? OR LOWER(tags) LIKE ? OR LOWER(category) LIKE ?
                ORDER BY (importance * 2 + access_count) DESC, timestamp DESC
                LIMIT ?
            """)
            ps.setString(1, queryLower)
            ps.setString(2, queryLower)
            ps.setString(3, queryLower)
            ps.setInt(4, limit)
            val rs = ps.executeQuery()
            val results = mutableListOf<MemoryEntry>()
            while (rs.next()) {
                results.add(resultSetToEntry(rs))
            }
            incrementAccessCount(results.map { it.id })
            return results
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to recall Hermes memory: ${e.message}")
            return emptyList()
        }
    }

    override fun delete(id: String): Boolean {
        try {
            val conn = connection ?: return false
            val ps = conn.prepareStatement("DELETE FROM memories WHERE id = ?")
            ps.setString(1, id)
            ps.executeUpdate()
            return true
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to delete Hermes memory: ${e.message}")
            return false
        }
    }

    override fun getAll(): List<MemoryEntry> {
        try {
            val conn = connection ?: return emptyList()
            val rs = conn.createStatement().executeQuery("SELECT * FROM memories ORDER BY timestamp DESC")
            val results = mutableListOf<MemoryEntry>()
            while (rs.next()) results.add(resultSetToEntry(rs))
            return results
        } catch (e: Exception) {
            return emptyList()
        }
    }

    override fun getByCategory(category: String): List<MemoryEntry> {
        try {
            val conn = connection ?: return emptyList()
            val ps = conn.prepareStatement("SELECT * FROM memories WHERE category = ? ORDER BY timestamp DESC")
            ps.setString(1, category)
            val rs = ps.executeQuery()
            val results = mutableListOf<MemoryEntry>()
            while (rs.next()) results.add(resultSetToEntry(rs))
            return results
        } catch (e: Exception) {
            return emptyList()
        }
    }

    override fun searchByTags(tags: List<String>): List<MemoryEntry> {
        try {
            val conn = connection ?: return emptyList()
            val conditions = tags.joinToString(" OR ") { "LOWER(tags) LIKE ?" }
            val ps = conn.prepareStatement("SELECT * FROM memories WHERE $conditions ORDER BY timestamp DESC")
            tags.forEachIndexed { i, tag ->
                ps.setString(i + 1, "%${tag.lowercase()}%")
            }
            val rs = ps.executeQuery()
            val results = mutableListOf<MemoryEntry>()
            while (rs.next()) results.add(resultSetToEntry(rs))
            return results
        } catch (e: Exception) {
            return emptyList()
        }
    }

    override fun count(): Int {
        try {
            val conn = connection ?: return 0
            val rs = conn.createStatement().executeQuery("SELECT COUNT(*) FROM memories")
            return if (rs.next()) rs.getInt(1) else 0
        } catch (e: Exception) {
            return 0
        }
    }

    private fun resultSetToEntry(rs: ResultSet): MemoryEntry {
        return MemoryEntry(
            id = rs.getString("id"),
            content = rs.getString("content"),
            category = rs.getString("category") ?: "general",
            tags = (rs.getString("tags") ?: "").split(",").filter { it.isNotEmpty() },
            timestamp = rs.getLong("timestamp"),
            importance = rs.getInt("importance"),
            accessCount = rs.getInt("access_count"),
            lastAccessed = rs.getLong("last_accessed")
        )
    }

    private fun incrementAccessCount(ids: List<String>) {
        try {
            val conn = connection ?: return
            val ps = conn.prepareStatement("UPDATE memories SET access_count = access_count + 1, last_accessed = ? WHERE id = ?")
            for (id in ids) {
                ps.setLong(1, System.currentTimeMillis())
                ps.setString(2, id)
                ps.addBatch()
            }
            ps.executeBatch()
        } catch (_: Exception) {}
    }

    fun close() {
        try {
            connection?.close()
        } catch (_: Exception) {}
    }

    companion object {
        private const val TAG = "HermesMemory"
    }
}
