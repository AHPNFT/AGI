package ai.frankenai.nativeapp.ui.screen

import ai.frankenai.nativeapp.R
import ai.frankenai.nativeapp.util.LogEntry
import ai.frankenai.nativeapp.util.RuntimeLogger
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ai.frankenai.nativeapp.ui.theme.AGIPrimary
import ai.frankenai.nativeapp.ui.theme.AGISurface
import ai.frankenai.nativeapp.ui.theme.AGISurfaceVariant
import ai.frankenai.nativeapp.ui.theme.AGIText
import ai.frankenai.nativeapp.ui.theme.AGITextSecondary
import ai.frankenai.nativeapp.ui.theme.AGISuccess
import ai.frankenai.nativeapp.ui.theme.AGIWarning
import ai.frankenai.nativeapp.ui.theme.AGIError

private val LevelError = Color(0xFFFF5252)
private val LevelWarn = Color(0xFFFFB74D)
private val LevelInfo = Color(0xFF42A5F5)
private val LevelDebug = Color(0xFF9E9E9E)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogViewerScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var searchQuery by remember { mutableStateOf("") }
    var filterLevel by remember { mutableStateOf<String?>(null) }
    var autoScroll by remember { mutableStateOf(true) }
    var entries by remember { mutableStateOf<List<LogEntry>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var refreshCounter by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        RuntimeLogger.init(context)
        withContext(Dispatchers.IO) {
            entries = RuntimeLogger.getRecentEntriesSafe(500)
        }
        isLoading = false
    }

    LaunchedEffect(Unit) {
        while (isActive) {
            delay(2000)
            withContext(Dispatchers.IO) {
                val newEntries = RuntimeLogger.getRecentEntriesSafe(500)
                if (newEntries.size != entries.size) {
                    entries = newEntries
                    refreshCounter++
                }
            }
        }
    }

    val filteredEntries = remember(entries, searchQuery, filterLevel, refreshCounter) {
        var result = entries
        if (filterLevel != null) {
            result = result.filter { it.level == filterLevel }
        }
        if (searchQuery.isNotBlank()) {
            val q = searchQuery.lowercase()
            result = result.filter {
                it.tag.lowercase().contains(q) || it.message.lowercase().contains(q)
            }
        }
        result
    }

    val levelCounts = remember(refreshCounter) {
        try {
            RuntimeLogger.getLevelCounts()
        } catch (e: Exception) {
            mapOf("ERROR" to 0, "WARN" to 0, "INFO" to 0, "DEBUG" to 0)
        }
    }

    val totalCount = remember(refreshCounter) {
        try {
            RuntimeLogger.getEntryCount()
        } catch (e: Exception) {
            0
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Terminal, contentDescription = null, tint = AGIPrimary, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.runtime_log), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = AGIPrimary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("$totalCount", fontSize = 12.sp, color = AGITextSecondary)
                }
            },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = AGIText)
                }
            },
            actions = {
                IconButton(onClick = {
                    scope.launch(Dispatchers.IO) {
                        val file = RuntimeLogger.exportToFile(context)
                        withContext(Dispatchers.Main) {
                            if (file != null) {
                                try {
                                    val uri = FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        file
                                    )
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(
                                        Intent.createChooser(shareIntent, context.getString(R.string.share_log))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                } catch (e: Exception) {
                                    Toast.makeText(context, "分享失败: ${e.message}", Toast.LENGTH_LONG).show()
                                }
                            } else {
                                Toast.makeText(context, "导出失败", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }) {
                    Icon(Icons.Filled.Download, contentDescription = null, tint = AGITextSecondary)
                }
                IconButton(onClick = {
                    RuntimeLogger.clear()
                    entries = emptyList()
                    Toast.makeText(context, "日志已清�?, Toast.LENGTH_SHORT).show()
                }) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = null, tint = AGIWarning)
                }
                IconButton(onClick = {
                    scope.launch(Dispatchers.IO) {
                        RuntimeLogger.clear()
                        RuntimeLogger.init(context)
                        withContext(Dispatchers.Main) {
                            entries = emptyList()
                            Toast.makeText(context, "日志已重�?, Toast.LENGTH_SHORT).show()
                        }
                    }
                }) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, tint = AGISuccess)
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = AGISurface)
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("搜索日志...", fontSize = 13.sp, color = AGITextSecondary) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = AGITextSecondary, modifier = Modifier.size(16.dp)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(10.dp)
            )

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LevelChip("全部", filterLevel == null, entries.size) { filterLevel = null }
                LevelChip("错误", filterLevel == "ERROR", levelCounts["ERROR"] ?: 0, LevelError) { filterLevel = if (filterLevel == "ERROR") null else "ERROR" }
                LevelChip("警告", filterLevel == "WARN", levelCounts["WARN"] ?: 0, LevelWarn) { filterLevel = if (filterLevel == "WARN") null else "WARN" }
                LevelChip("信息", filterLevel == "INFO", levelCounts["INFO"] ?: 0, LevelInfo) { filterLevel = if (filterLevel == "INFO") null else "INFO" }
                LevelChip("调试", filterLevel == "DEBUG", levelCounts["DEBUG"] ?: 0, LevelDebug) { filterLevel = if (filterLevel == "DEBUG") null else "DEBUG" }
            }
        }

        HorizontalDivider(color = AGISurfaceVariant, thickness = 1.dp)

        if (isLoading) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    androidx.compose.material3.CircularProgressIndicator(color = AGIPrimary)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("加载日志�?..", color = AGITextSecondary, fontSize = 14.sp)
                }
            }
        } else if (filteredEntries.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.Terminal, contentDescription = null, tint = AGITextSecondary, modifier = Modifier.size(48.dp))
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("暂无日志", color = AGITextSecondary, fontSize = 14.sp)
                    if (searchQuery.isNotBlank() || filterLevel != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("尝试更改筛选条�?, color = AGITextSecondary, fontSize = 12.sp)
                    }
                }
            }
        } else {
            val listState = rememberLazyListState()

            LaunchedEffect(filteredEntries.size) {
                if (autoScroll && filteredEntries.isNotEmpty()) {
                    listState.animateScrollToItem(filteredEntries.size - 1)
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 4.dp)
            ) {
                itemsIndexed(filteredEntries) { _, entry ->
                    LogEntryRow(entry)
                }
            }
        }
    }
}

@Composable
private fun LevelChip(
    label: String,
    selected: Boolean,
    count: Int,
    color: Color = AGIPrimary,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (selected) color.copy(alpha = 0.15f) else Color.Transparent,
            contentColor = if (selected) color else AGITextSecondary
        ),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp),
        border = if (selected) androidx.compose.foundation.BorderStroke(1.dp, color)
        else androidx.compose.foundation.BorderStroke(1.dp, AGISurfaceVariant)
    ) {
        Text(label, fontSize = 10.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
        Spacer(modifier = Modifier.width(2.dp))
        Text(count.toString(), fontSize = 9.sp)
    }
}

@Composable
private fun LogEntryRow(entry: LogEntry) {
    val levelColor = when (entry.level) {
        "ERROR" -> LevelError
        "WARN" -> LevelWarn
        "INFO" -> LevelInfo
        else -> LevelDebug
    }

    val bgColor = when (entry.level) {
        "ERROR" -> LevelError.copy(alpha = 0.05f)
        "WARN" -> LevelWarn.copy(alpha = 0.03f)
        else -> Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(bgColor, RoundedCornerShape(4.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            if (entry.timestamp.length > 11) entry.timestamp.substring(11) else entry.timestamp,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            color = AGITextSecondary,
            modifier = Modifier.width(80.dp)
        )
        Box(
            modifier = Modifier
                .width(42.dp)
                .background(levelColor.copy(alpha = 0.2f), RoundedCornerShape(3.dp))
                .padding(horizontal = 4.dp, vertical = 1.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                entry.level,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                color = levelColor,
                fontFamily = FontFamily.Monospace
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            entry.tag,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
            color = AGIPrimary,
            modifier = Modifier.width(100.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            entry.message.take(300),
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            color = AGIText,
            modifier = Modifier.weight(1f),
            maxLines = 3
        )
    }
}
