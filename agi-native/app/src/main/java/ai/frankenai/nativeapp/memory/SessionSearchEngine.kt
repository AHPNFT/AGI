package ai.frankenai.nativeapp.memory

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SessionRecord(
    val sessionId: String,
    val platform: String,
    val title: String,
    val content: String,
    val timestamp: Long,
    val turnNumber: Int = 0
)

data class SessionSearchResult(
    val sessionId: String,
    val platform: String,
    val title: String,
    val snippet: String,
    val relevanceScore: Float,
    val timestamp: Long,
    val turnNumber: Int
)

class SessionSearchEngine(context: Context) {

    companion object {
        const val DB_NAME = "session_search.db"
        const val DB_VERSION = 1
        private const val TABLE_SESSIONS = "sessions"
        private const val TABLE_FTS = "sessions_fts"
    }

    private val dbHelper = SessionSearchDbHelper(context)

    suspend fun addSession(session: SessionRecord): Boolean = withContext(Dispatchers.IO) {
        try {
            val db = dbHelper.writableDatabase
            val values = ContentValues().apply {
                put("session_id", session.sessionId)
                put("platform", session.platform)
                put("title", session.title)
                put("content", session.content)
                put("timestamp", session.timestamp)
                put("turn_number", session.turnNumber)
            }
            db.insert(TABLE_SESSIONS, null, values)
            true
        } catch (e: Exception) {
            false
        }
    }

    suspend fun searchSessions(query: String, limit: Int = 10): List<SessionSearchResult> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList<SessionSearchResult>()

        try {
            val db = dbHelper.readableDatabase
            val results = mutableListOf<SessionSearchResult>()

            val cursor = db.rawQuery("""
                SELECT s.session_id, s.platform, s.title, s.content, s.timestamp, s.turn_number,
                       rank as relevance_score
                FROM $TABLE_FTS f
                JOIN $TABLE_SESSIONS s ON f.rowid = s.rowid
                WHERE $TABLE_FTS MATCH ?
                ORDER BY rank
                LIMIT ?
            """, arrayOf(query, limit.toString()))

            cursor.use {
                while (it.moveToNext()) {
                    results.add(SessionSearchResult(
                        sessionId = it.getString(0),
                        platform = it.getString(1),
                        title = it.getString(2),
                        snippet = extractSnippet(it.getString(3), query),
                        relevanceScore = it.getFloat(6),
                        timestamp = it.getLong(4),
                        turnNumber = it.getInt(5)
                    ))
                }
            }

            results
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun getSessionsByPlatform(platform: String, limit: Int = 20): List<SessionRecord> = withContext(Dispatchers.IO) {
        try {
            val db = dbHelper.readableDatabase
            val sessions = mutableListOf<SessionRecord>()

            val cursor = db.query(
                TABLE_SESSIONS,
                null,
                "platform = ?",
                arrayOf(platform),
                null,
                null,
                "timestamp DESC",
                limit.toString()
            )

            cursor.use {
                while (it.moveToNext()) {
                    sessions.add(SessionRecord(
                        sessionId = it.getString(it.getColumnIndexOrThrow("session_id")),
                        platform = it.getString(it.getColumnIndexOrThrow("platform")),
                        title = it.getString(it.getColumnIndexOrThrow("title")),
                        content = it.getString(it.getColumnIndexOrThrow("content")),
                        timestamp = it.getLong(it.getColumnIndexOrThrow("timestamp")),
                        turnNumber = it.getInt(it.getColumnIndexOrThrow("turn_number"))
                    ))
                }
            }

            sessions
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun getSession(sessionId: String): SessionRecord? = withContext(Dispatchers.IO) {
        try {
            val db = dbHelper.readableDatabase
            val cursor = db.query(
                TABLE_SESSIONS,
                null,
                "session_id = ?",
                arrayOf(sessionId),
                null,
                null,
                null,
                "1"
            )

            cursor.use {
                if (it.moveToFirst()) {
                    SessionRecord(
                        sessionId = it.getString(it.getColumnIndexOrThrow("session_id")),
                        platform = it.getString(it.getColumnIndexOrThrow("platform")),
                        title = it.getString(it.getColumnIndexOrThrow("title")),
                        content = it.getString(it.getColumnIndexOrThrow("content")),
                        timestamp = it.getLong(it.getColumnIndexOrThrow("timestamp")),
                        turnNumber = it.getInt(it.getColumnIndexOrThrow("turn_number"))
                    )
                } else null
            }
        } catch (e: Exception) {
            null
        }
    }

    suspend fun deleteSession(sessionId: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val db = dbHelper.writableDatabase
            db.delete(TABLE_SESSIONS, "session_id = ?", arrayOf(sessionId)) > 0
        } catch (e: Exception) {
            false
        }
    }

    suspend fun getRecentSessions(limit: Int = 10): List<SessionRecord> = withContext(Dispatchers.IO) {
        try {
            val db = dbHelper.readableDatabase
            val sessions = mutableListOf<SessionRecord>()

            val cursor = db.query(
                TABLE_SESSIONS,
                null,
                null,
                null,
                null,
                null,
                "timestamp DESC",
                limit.toString()
            )

            cursor.use {
                while (it.moveToNext()) {
                    sessions.add(SessionRecord(
                        sessionId = it.getString(it.getColumnIndexOrThrow("session_id")),
                        platform = it.getString(it.getColumnIndexOrThrow("platform")),
                        title = it.getString(it.getColumnIndexOrThrow("title")),
                        content = it.getString(it.getColumnIndexOrThrow("content")),
                        timestamp = it.getLong(it.getColumnIndexOrThrow("timestamp")),
                        turnNumber = it.getInt(it.getColumnIndexOrThrow("turn_number"))
                    ))
                }
            }

            sessions
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun getSessionCount(): Int = withContext(Dispatchers.IO) {
        try {
            val db = dbHelper.readableDatabase
            val cursor = db.rawQuery("SELECT COUNT(*) FROM $TABLE_SESSIONS", null)
            cursor.use {
                if (it.moveToFirst()) it.getInt(0) else 0
            }
        } catch (e: Exception) {
            0
        }
    }

    private fun extractSnippet(content: String, query: String, maxLength: Int = 200): String {
        val queryTerms = query.split(" ").filter { it.length > 2 }
        if (queryTerms.isEmpty()) return content.take(maxLength)

        var bestStart = 0
        var bestScore = 0

        for (term in queryTerms) {
            val index = content.indexOf(term, ignoreCase = true)
            if (index >= 0) {
                val score = term.length
                if (score > bestScore) {
                    bestScore = score
                    bestStart = maxOf(0, index - 50)
                }
            }
        }

        val snippet = content.substring(
            bestStart,
            minOf(bestStart + maxLength, content.length)
        )

        return if (bestStart > 0) "...$snippet" else snippet
    }
}

class SessionSearchDbHelper(context: Context) : SQLiteOpenHelper(context, SessionSearchEngine.DB_NAME, null, SessionSearchEngine.DB_VERSION) {

    companion object {
        private const val TABLE_SESSIONS = "sessions"
        private const val TABLE_FTS = "sessions_fts"
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE $TABLE_SESSIONS (
                rowid INTEGER PRIMARY KEY AUTOINCREMENT,
                session_id TEXT NOT NULL,
                platform TEXT NOT NULL,
                title TEXT,
                content TEXT NOT NULL,
                timestamp INTEGER NOT NULL,
                turn_number INTEGER DEFAULT 0
            )
        """)

        db.execSQL("""
            CREATE VIRTUAL TABLE $TABLE_FTS USING fts5(
                session_id,
                platform,
                title,
                content,
                content='$TABLE_SESSIONS',
                content_rowid='rowid',
                tokenize='unicode61 remove_diacritics 1'
            )
        """)

        db.execSQL("""
            CREATE TRIGGER sessions_ai AFTER INSERT ON $TABLE_SESSIONS BEGIN
                INSERT INTO $TABLE_FTS(rowid, session_id, platform, title, content)
                VALUES (new.rowid, new.session_id, new.platform, new.title, new.content);
            END
        """)

        db.execSQL("""
            CREATE TRIGGER sessions_ad AFTER DELETE ON $TABLE_SESSIONS BEGIN
                INSERT INTO $TABLE_FTS($TABLE_FTS, rowid, session_id, platform, title, content)
                VALUES ('delete', old.rowid, old.session_id, old.platform, old.title, old.content);
            END
        """)

        db.execSQL("""
            CREATE TRIGGER sessions_au AFTER UPDATE ON $TABLE_SESSIONS BEGIN
                INSERT INTO $TABLE_FTS($TABLE_FTS, rowid, session_id, platform, title, content)
                VALUES ('delete', old.rowid, old.session_id, old.platform, old.title, old.content);
                INSERT INTO $TABLE_FTS(rowid, session_id, platform, title, content)
                VALUES (new.rowid, new.session_id, new.platform, new.title, new.content);
            END
        """)

        db.execSQL("CREATE INDEX idx_sessions_platform ON $TABLE_SESSIONS(platform)")
        db.execSQL("CREATE INDEX idx_sessions_timestamp ON $TABLE_SESSIONS(timestamp DESC)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS $TABLE_FTS")
        db.execSQL("DROP TABLE IF EXISTS $TABLE_SESSIONS")
        onCreate(db)
    }
}
