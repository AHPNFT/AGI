package ai.frankenai.nativeapp.util

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Insights 用量分析引擎 �?学习 Hermes �?/insights 命令
 * 
 * 功能�?
 * 1. Token 消耗统�?
 * 2. 成本估算
 * 3. 工具使用模式分析
 * 4. 会话活跃度统�?
 * 5. 模型使用分布
 */
object InsightsEngine {
    private const val TAG = "InsightsEngine"
    private const val USAGE_LOG = "usage_log.jsonl"
    private const val TOOL_USAGE_LOG = "tool_usage_log.jsonl"

    data class UsageEntry(
        val timestamp: Long,
        val sessionId: String,
        val model: String,
        val provider: String,
        val inputTokens: Int,
        val outputTokens: Int,
        val totalTokens: Int,
        val costUsd: Double,
        val duration: Long,
        val success: Boolean
    )

    data class ToolUsageEntry(
        val timestamp: Long,
        val sessionId: String,
        val toolName: String,
        val success: Boolean,
        val duration: Long
    )

    data class InsightsReport(
        val period: String,
        val totalSessions: Int,
        val totalMessages: Int,
        val totalTokens: TokenStats,
        val totalCost: CostStats,
        val topTools: List<ToolStats>,
        val modelDistribution: Map<String, Int>,
        val dailyActivity: Map<String, Int>,
        val successRate: Double,
        val avgResponseTime: Long
    )

    data class TokenStats(
        val input: Long,
        val output: Long,
        val total: Long,
        val avgPerMessage: Double
    )

    data class CostStats(
        val total: Double,
        val avgPerMessage: Double,
        val avgPerToken: Double
    )

    data class ToolStats(
        val name: String,
        val usageCount: Int,
        val successRate: Double,
        val avgDuration: Long
    )

    // 内存缓存
    private val usageCache = mutableListOf<UsageEntry>()
    private val toolUsageCache = mutableListOf<ToolUsageEntry>()

    /**
     * 记录用量
     */
    suspend fun recordUsage(context: Context, entry: UsageEntry) {
        usageCache.add(entry)
        persistUsage(context, entry)
    }

    /**
     * 记录工具使用
     */
    suspend fun recordToolUsage(context: Context, entry: ToolUsageEntry) {
        toolUsageCache.add(entry)
        persistToolUsage(context, entry)
    }

    /**
     * 生成 Insights 报告
     */
    suspend fun generateReport(context: Context, days: Int = 7): InsightsReport {
        return withContext(Dispatchers.IO) {
            try {
                val cutoffTime = System.currentTimeMillis() - (days * 24 * 60 * 60 * 1000L)
                
                // 加载日志
                val usageEntries = loadUsageLog(context).filter { it.timestamp >= cutoffTime }
                val toolEntries = loadToolUsageLog(context).filter { it.timestamp >= cutoffTime }

                // Token 统计
                val totalInputTokens = usageEntries.sumOf { it.inputTokens.toLong() }
                val totalOutputTokens = usageEntries.sumOf { it.outputTokens.toLong() }
                val totalTokens = totalInputTokens + totalOutputTokens
                val messageCount = usageEntries.size

                // 成本统计
                val totalCost = usageEntries.sumOf { it.costUsd }

                // 工具统计
                val toolStats = toolEntries
                    .groupBy { it.toolName }
                    .map { (name, entries) ->
                        ToolStats(
                            name = name,
                            usageCount = entries.size,
                            successRate = entries.count { it.success }.toDouble() / entries.size,
                            avgDuration = entries.map { it.duration }.average().toLong()
                        )
                    }
                    .sortedByDescending { it.usageCount }
                    .take(10)

                // 模型分布
                val modelDistribution = usageEntries
                    .groupBy { it.model }
                    .mapValues { it.value.size }

                // 每日活跃�?
                val dailyActivity = usageEntries
                    .groupBy { formatDate(it.timestamp) }
                    .mapValues { it.value.size }

                // 成功�?
                val successRate = if (usageEntries.isNotEmpty()) {
                    usageEntries.count { it.success }.toDouble() / usageEntries.size
                } else {
                    0.0
                }

                // 平均响应时间
                val avgResponseTime = if (usageEntries.isNotEmpty()) {
                    usageEntries.map { it.duration }.average().toLong()
                } else {
                    0L
                }

                // 独立会话�?
                val uniqueSessions = usageEntries.map { it.sessionId }.toSet().size

                InsightsReport(
                    period = "Last $days days",
                    totalSessions = uniqueSessions,
                    totalMessages = messageCount,
                    totalTokens = TokenStats(
                        input = totalInputTokens,
                        output = totalOutputTokens,
                        total = totalTokens,
                        avgPerMessage = if (messageCount > 0) totalTokens.toDouble() / messageCount else 0.0
                    ),
                    totalCost = CostStats(
                        total = totalCost,
                        avgPerMessage = if (messageCount > 0) totalCost / messageCount else 0.0,
                        avgPerToken = if (totalTokens > 0) totalCost / totalTokens else 0.0
                    ),
                    topTools = toolStats,
                    modelDistribution = modelDistribution,
                    dailyActivity = dailyActivity,
                    successRate = successRate,
                    avgResponseTime = avgResponseTime
                )
            } catch (e: Exception) {
                Log.e(TAG, "Failed to generate report", e)
                InsightsReport(
                    period = "Error",
                    totalSessions = 0,
                    totalMessages = 0,
                    totalTokens = TokenStats(0, 0, 0, 0.0),
                    totalCost = CostStats(0.0, 0.0, 0.0),
                    topTools = emptyList(),
                    modelDistribution = emptyMap(),
                    dailyActivity = emptyMap(),
                    successRate = 0.0,
                    avgResponseTime = 0L
                )
            }
        }
    }

    /**
     * 格式化报告为可读文本
     */
    fun formatReport(report: InsightsReport): String {
        return buildString {
            append("📊 frankenAI Insights - ${report.period}\n\n")
            
            append("📈 概览\n")
            append("  会话�? ${report.totalSessions}\n")
            append("  消息�? ${report.totalMessages}\n")
            append("  成功�? ${"%.1f".format(report.successRate * 100)}%\n")
            append("  平均响应: ${report.avgResponseTime}ms\n\n")

            append("🔢 Token 统计\n")
            append("  输入: ${formatNumber(report.totalTokens.input)}\n")
            append("  输出: ${formatNumber(report.totalTokens.output)}\n")
            append("  总计: ${formatNumber(report.totalTokens.total)}\n")
            append("  平均/消息: ${"%.0f".format(report.totalTokens.avgPerMessage)}\n\n")

            append("💰 成本统计\n")
            append("  总计: $${"%.4f".format(report.totalCost.total)}\n")
            append("  平均/消息: $${"%.4f".format(report.totalCost.avgPerMessage)}\n\n")

            if (report.topTools.isNotEmpty()) {
                append("🛠�?常用工具\n")
                report.topTools.forEachIndexed { index, tool ->
                    append("  ${index + 1}. ${tool.name}: ${tool.usageCount}�?(${tool.successRate * 100}%) \n")
                }
                append("\n")
            }

            if (report.modelDistribution.isNotEmpty()) {
                append("🤖 模型分布\n")
                report.modelDistribution.entries.sortedByDescending { it.value }.forEach { (model, count) ->
                    append("  $model: ${count}次\n")
                }
                append("\n")
            }

            if (report.dailyActivity.isNotEmpty()) {
                append("📅 每日活跃度\n")
                report.dailyActivity.entries.sortedBy { it.key }.forEach { (date, count) ->
                    append("  $date: ${"�?.repeat(count.coerceAtMost(20))} ($count)\n")
                }
            }
        }
    }

    /**
     * 获取成本估算（按模型�?
     */
    fun estimateCost(model: String, inputTokens: Int, outputTokens: Int): Double {
        // 简化的定价表（USD per 1K tokens�?
        val pricing = mapOf(
            "gpt-4" to Pair(0.03, 0.06),
            "gpt-3.5-turbo" to Pair(0.0015, 0.002),
            "claude-3-opus" to Pair(0.015, 0.075),
            "claude-3-sonnet" to Pair(0.003, 0.015),
            "claude-3-haiku" to Pair(0.00025, 0.00125),
            "qwen2.5" to Pair(0.001, 0.002),
            "llama-3" to Pair(0.0005, 0.001)
        )

        val (inputPrice, outputPrice) = pricing.entries.find { (key, _) ->
            model.contains(key, ignoreCase = true)
        }?.value ?: Pair(0.001, 0.002)

        return (inputTokens / 1000.0 * inputPrice) + (outputTokens / 1000.0 * outputPrice)
    }

    // ========== 私有方法 ==========

    private fun persistUsage(context: Context, entry: UsageEntry) {
        try {
            val logFile = File(context.filesDir, USAGE_LOG)
            val json = JSONObject().apply {
                put("timestamp", entry.timestamp)
                put("sessionId", entry.sessionId)
                put("model", entry.model)
                put("provider", entry.provider)
                put("inputTokens", entry.inputTokens)
                put("outputTokens", entry.outputTokens)
                put("totalTokens", entry.totalTokens)
                put("costUsd", entry.costUsd)
                put("duration", entry.duration)
                put("success", entry.success)
            }
            logFile.appendText(json.toString() + "\n")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to persist usage", e)
        }
    }

    private fun persistToolUsage(context: Context, entry: ToolUsageEntry) {
        try {
            val logFile = File(context.filesDir, TOOL_USAGE_LOG)
            val json = JSONObject().apply {
                put("timestamp", entry.timestamp)
                put("sessionId", entry.sessionId)
                put("toolName", entry.toolName)
                put("success", entry.success)
                put("duration", entry.duration)
            }
            logFile.appendText(json.toString() + "\n")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to persist tool usage", e)
        }
    }

    private fun loadUsageLog(context: Context): List<UsageEntry> {
        return try {
            val logFile = File(context.filesDir, USAGE_LOG)
            if (!logFile.exists()) return emptyList()

            logFile.readLines().mapNotNull { line ->
                try {
                    val json = JSONObject(line)
                    UsageEntry(
                        timestamp = json.getLong("timestamp"),
                        sessionId = json.getString("sessionId"),
                        model = json.getString("model"),
                        provider = json.getString("provider"),
                        inputTokens = json.getInt("inputTokens"),
                        outputTokens = json.getInt("outputTokens"),
                        totalTokens = json.getInt("totalTokens"),
                        costUsd = json.getDouble("costUsd"),
                        duration = json.getLong("duration"),
                        success = json.getBoolean("success")
                    )
                } catch (e: Exception) {
                    null
                }
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun loadToolUsageLog(context: Context): List<ToolUsageEntry> {
        return try {
            val logFile = File(context.filesDir, TOOL_USAGE_LOG)
            if (!logFile.exists()) return emptyList()

            logFile.readLines().mapNotNull { line ->
                try {
                    val json = JSONObject(line)
                    ToolUsageEntry(
                        timestamp = json.getLong("timestamp"),
                        sessionId = json.getString("sessionId"),
                        toolName = json.getString("toolName"),
                        success = json.getBoolean("success"),
                        duration = json.getLong("duration")
                    )
                } catch (e: Exception) {
                    null
                }
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun formatDate(timestamp: Long): String {
        return SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(timestamp))
    }

    private fun formatNumber(num: Long): String {
        return when {
            num >= 1_000_000 -> "${num / 1_000_000}M"
            num >= 1_000 -> "${num / 1_000}K"
            else -> num.toString()
        }
    }
}
