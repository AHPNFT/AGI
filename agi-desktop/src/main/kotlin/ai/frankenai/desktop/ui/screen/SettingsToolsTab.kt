package ai.frankenai.desktop.ui.screen

import ai.frankenai.desktop.ui.theme.AppColors
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

import ai.frankenai.desktop.llm.ToolRegistry
import ai.frankenai.desktop.util.string
import ai.frankenai.desktop.agent.mcp.McpServer
import ai.frankenai.desktop.util.Strings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState

@Composable
internal fun ToolsTab() {
    val toolNames = ToolRegistry.getAllToolNames()
    val grouped = toolNames.groupBy { name ->
        when {
            name.startsWith("shell") || name == "execute_code" || name == "get_system_info" || name == "get_device_info" -> string("group_system")
            name.startsWith("web") -> string("group_web")
            name.startsWith("read") || name.startsWith("write") || name.startsWith("list") || name.startsWith("delete") || name.startsWith("move") -> string("group_files")
            name.startsWith("open") || name == "set_clipboard" || name == "show_notification" || name == "take_screenshot" || name == "open_file" -> string("group_desktop")
            name.startsWith("todo") -> string("group_tasks")
            name.startsWith("cron") -> string("group_scheduler")
            name.startsWith("memory") || name == "session_search" -> string("group_memory")
            name.startsWith("context") -> string("group_context")
            name.startsWith("tool_permission") -> string("group_permissions")
            name.startsWith("list_cloud") || name.startsWith("switch_cloud") -> string("group_model")
            else -> string("group_other")
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { SectionHeader(string("registered_tools")) }
        item {
            Text(string("total_tools", toolNames.size), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Spacer(modifier = Modifier.height(8.dp))
        }
        for ((group, tools) in grouped) {
            item {
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(group, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(tools.joinToString(", "), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(32.dp)) }
    }
}
