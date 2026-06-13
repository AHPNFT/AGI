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

import java.io.File
import ai.frankenai.desktop.util.Strings
import ai.frankenai.desktop.util.string
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically

@Composable
internal fun LogsTab(workspacePath: String) {
    var logContent by remember { mutableStateOf("") }
    var autoRefresh by remember { mutableStateOf(true) }

    LaunchedEffect(autoRefresh) {
        while (autoRefresh) {
            val logDir = File(workspacePath, "logs")
            val logFile = logDir.listFiles()?.maxByOrNull { it.lastModified() }
            if (logFile != null && logFile.exists()) {
                val lines = logFile.readLines().takeLast(100)
                logContent = lines.joinToString("\n")
            } else {
                logContent = "${Strings.get("no_logs")} ${logDir.absolutePath}"
            }
            kotlinx.coroutines.delay(2000)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { SectionHeader(string("runtime_logs")) }
        item {
            Card(modifier = Modifier.fillMaxWidth().heightIn(min = 300.dp, max = 500.dp), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(string("runtime_log"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Row {
                            Text(string("auto_refresh"), style = MaterialTheme.typography.bodySmall)
                            Switch(checked = autoRefresh, onCheckedChange = { autoRefresh = it }, modifier = Modifier.height(24.dp))
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Card(modifier = Modifier.fillMaxWidth().weight(1f), shape = RoundedCornerShape(8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Box(modifier = Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
                            Text(logContent, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp), modifier = Modifier.padding(8.dp))
                        }
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(32.dp)) }
    }
}
