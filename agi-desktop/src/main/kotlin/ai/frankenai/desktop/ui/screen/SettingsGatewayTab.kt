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

import ai.frankenai.desktop.agent.gateway.GatewayServer
import ai.frankenai.desktop.agent.mcp.McpServer
import ai.frankenai.desktop.util.string
import ai.frankenai.desktop.util.Strings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState

@Composable
internal fun GatewayTab(
    gatewayRunning: Boolean,
    mcpRunning: Boolean,
    onToggleGateway: () -> Unit,
    onToggleMcp: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { SectionHeader(string("gateway")) }
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(string("gateway"), style = MaterialTheme.typography.titleMedium)
                            Text("HTTP API on port 8080 for external integrations", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Button(onClick = onToggleGateway, colors = ButtonDefaults.buttonColors(containerColor = if (gatewayRunning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary), shape = RoundedCornerShape(8.dp)) {
                            Text(if (gatewayRunning) string("stop") else "Start")
                        }
                    }
                    if (gatewayRunning) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Running on http://localhost:8080", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        Text("Dashboard: http://localhost:8080/", style = MaterialTheme.typography.bodySmall)
                        Text("Chat API: POST /api/chat", style = MaterialTheme.typography.bodySmall)
                        Text("Stream API: POST /api/chat/stream", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        item { SectionHeader("MCP Server") }
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("MCP Protocol Server", style = MaterialTheme.typography.titleMedium)
                            Text("Model Context Protocol on port 5100", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Button(onClick = onToggleMcp, colors = ButtonDefaults.buttonColors(containerColor = if (mcpRunning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary), shape = RoundedCornerShape(8.dp)) {
                            Text(if (mcpRunning) "Stop" else "Start")
                        }
                    }
                    if (mcpRunning) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("Running on port 5100", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(32.dp)) }
    }
}
