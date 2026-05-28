package ai.frankenai.nativeapp.ui.screen

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.frankenai.nativeapp.R
import ai.frankenai.nativeapp.ui.theme.AGIAccent
import ai.frankenai.nativeapp.ui.theme.AGIPrimary
import ai.frankenai.nativeapp.ui.theme.AGISurface
import ai.frankenai.nativeapp.util.ModelTokenStats
import ai.frankenai.nativeapp.util.TokenUsageTracker
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TokenStatsScreen(onNavigateBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var stats by remember { mutableStateOf<Map<String, ModelTokenStats>>(emptyMap()) }

    LaunchedEffect(Unit) {
        TokenUsageTracker.getStatsFlow(context).collectLatest {
            stats = it
        }
    }

    val totalPromptTokens = stats.values.sumOf { it.promptTokens }
    val totalCompletionTokens = stats.values.sumOf { it.completionTokens }
    val totalTokens = stats.values.sumOf { it.totalTokens }
    val totalRequests = stats.values.sumOf { it.requestCount }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.token_stats),
                        color = AGIPrimary,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = null, tint = AGIPrimary)
                    }
                },
                actions = {
                    IconButton(onClick = {
                        scope.launch {
                            TokenUsageTracker.clearStats(context)
                        }
                    }) {
                        Icon(Icons.Filled.Delete, contentDescription = null, tint = AGIAccent)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = AGISurface)
            )
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 16.dp)
        ) {
            item {
                SummaryCard(
                    totalPromptTokens = totalPromptTokens,
                    totalCompletionTokens = totalCompletionTokens,
                    totalTokens = totalTokens,
                    totalRequests = totalRequests
                )
                Spacer(modifier = Modifier.height(16.dp))
            }

            item {
                Text(
                    text = stringResource(R.string.stats_by_model),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = AGIPrimary,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }

            val sortedStats = stats.values.sortedByDescending { it.totalTokens }
            items(sortedStats) { modelStats ->
                ModelStatsCard(modelStats = modelStats)
                Spacer(modifier = Modifier.height(8.dp))
            }

            if (stats.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                Icons.Filled.Analytics,
                                contentDescription = null,
                                tint = Color.Gray,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.no_stats_yet),
                                color = Color.Gray,
                                fontSize = 16.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryCard(
    totalPromptTokens: Long,
    totalCompletionTokens: Long,
    totalTokens: Long,
    totalRequests: Long
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = AGISurface),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Text(
                text = stringResource(R.string.total_usage),
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = AGIPrimary,
                modifier = Modifier.padding(bottom = 12.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                SummaryItem(
                    label = stringResource(R.string.prompt_tokens),
                    value = formatNumber(totalPromptTokens),
                    icon = Icons.Filled.Input,
                    color = Color(0xFF4CAF50)
                )
                SummaryItem(
                    label = stringResource(R.string.completion_tokens),
                    value = formatNumber(totalCompletionTokens),
                    icon = Icons.Filled.Output,
                    color = Color(0xFF2196F3)
                )
                SummaryItem(
                    label = stringResource(R.string.total_tokens),
                    value = formatNumber(totalTokens),
                    icon = Icons.Filled.Analytics,
                    color = AGIAccent
                )
                SummaryItem(
                    label = stringResource(R.string.total_requests),
                    value = formatNumber(totalRequests),
                    icon = Icons.Filled.Chat,
                    color = Color(0xFFFF9800)
                )
            }
        }
    }
}

@Composable
private fun SummaryItem(
    label: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    color: Color
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(24.dp))
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = AGIPrimary
        )
        Text(
            text = label,
            fontSize = 12.sp,
            color = Color.Gray
        )
    }
}

@Composable
private fun ModelStatsCard(modelStats: ModelTokenStats) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = AGISurface),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = modelStats.modelName,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = AGIPrimary,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = formatTimestamp(modelStats.lastUsedTimestamp),
                    fontSize = 12.sp,
                    color = Color.Gray
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                ModelStatItem(
                    label = stringResource(R.string.prompt_tokens),
                    value = formatNumber(modelStats.promptTokens),
                    color = Color(0xFF4CAF50)
                )
                ModelStatItem(
                    label = stringResource(R.string.completion_tokens),
                    value = formatNumber(modelStats.completionTokens),
                    color = Color(0xFF2196F3)
                )
                ModelStatItem(
                    label = stringResource(R.string.total_tokens),
                    value = formatNumber(modelStats.totalTokens),
                    color = AGIAccent
                )
                ModelStatItem(
                    label = stringResource(R.string.requests),
                    value = formatNumber(modelStats.requestCount),
                    color = Color(0xFFFF9800)
                )
            }
        }
    }
}

@Composable
private fun ModelStatItem(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = color
        )
        Text(
            text = label,
            fontSize = 11.sp,
            color = Color.Gray
        )
    }
}

private fun formatNumber(value: Long): String {
    return when {
        value >= 1_000_000 -> String.format("%.1fM", value / 1_000_000.0)
        value >= 1_000 -> String.format("%.1fK", value / 1_000.0)
        else -> value.toString()
    }
}

private fun formatTimestamp(timestamp: Long): String {
    if (timestamp == 0L) return ""
    val sdf = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
    return sdf.format(Date(timestamp))
}
