package ai.frankenai.nativeapp.gateway

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class TaskRecord(
    val id: String,
    val type: String,
    val status: String,
    val createdAt: Long,
    val updatedAt: Long,
    val metadata: JSONObject,
    val result: JSONObject? = null,
    val error: String? = null
)

class TaskTracker {
    companion object {
        private const val TAG = "TaskTracker"
        private const val MAX_TASKS = 5000
    }

    private val tasks = ConcurrentHashMap<String, TaskRecord>()
    private val taskOrder = mutableListOf<String>()

    fun createTask(type: String, metadata: JSONObject = JSONObject()): TaskRecord {
        val task = TaskRecord(
            id = UUID.randomUUID().toString(),
            type = type,
            status = "pending",
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
            metadata = metadata
        )

        tasks[task.id] = task
        taskOrder.add(task.id)

        if (tasks.size > MAX_TASKS) {
            cleanupOldTasks()
        }

        Log.d(TAG, "Created task: ${task.id} ($type)")
        return task
    }

    fun updateTask(taskId: String, status: String, result: JSONObject? = null, error: String? = null): TaskRecord? {
        val task = tasks[taskId] ?: return null
        val updated = task.copy(
            status = status,
            updatedAt = System.currentTimeMillis(),
            result = result,
            error = error
        )

        tasks[taskId] = updated
        return updated
    }

    fun getTask(taskId: String): TaskRecord? = tasks[taskId]

    fun listTasks(type: String? = null, status: String? = null, limit: Int = 50): JSONArray {
        val filtered = tasks.values.filter { task ->
            (type == null || task.type == type) &&
            (status == null || task.status == status)
        }

        return JSONArray().apply {
            val sorted = filtered.sortedByDescending { it.createdAt }
            sorted.take(limit).forEach { task ->
                put(task.toJson())
            }
        }
    }

    fun getTaskStats(): JSONObject {
        val byStatus = tasks.values.groupBy { it.status }
        val byType = tasks.values.groupBy { it.type }

        return JSONObject().apply {
            put("total", tasks.size)
            put("byStatus", JSONObject().apply {
                byStatus.forEach { (status, list) ->
                    put(status, list.size)
                }
            })
            put("byType", JSONObject().apply {
                byType.forEach { (type, list) ->
                    put(type, list.size)
                }
            })
        }
    }

    private fun cleanupOldTasks() {
        val toRemove = taskOrder.take(tasks.size - MAX_TASKS + 100)
        toRemove.forEach { id ->
            tasks.remove(id)
        }
        taskOrder.removeAll(toRemove.toSet())
    }
}

fun TaskRecord.toJson(): JSONObject {
    return JSONObject().apply {
        put("id", id)
        put("type", type)
        put("status", status)
        put("createdAt", createdAt)
        put("updatedAt", updatedAt)
        put("metadata", metadata)
        result?.let { put("result", it) }
        error?.let { put("error", it) }
    }
}
