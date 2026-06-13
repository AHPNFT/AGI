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

import ai.frankenai.desktop.agent.skills.frankenAISkillManager
import ai.frankenai.desktop.agent.skills.SkillInfo
import ai.frankenai.desktop.agent.market.MarketSearchService
import ai.frankenai.desktop.agent.market.MarketItem
import kotlinx.coroutines.launch
import java.io.File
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
internal fun SkillsTab(
    installedSkills: List<SkillInfo>,
    marketResults: List<MarketItem>,
    marketQuery: String,
    onRefreshSkills: () -> Unit,
    onSearchMarket: (String) -> Unit,
    onInstallSkill: (String) -> Unit,
    onMarketQueryChange: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { SectionHeader(string("skills")) }
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("${installedSkills.size} ${string("skills")}", style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = onRefreshSkills) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(string("refresh"))
                }
            }
        }
        items(installedSkills.size) { index ->
            val skill = installedSkills[index]
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Row(modifier = Modifier.padding(12.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (skill.isEnabled) Icons.Default.CheckCircle else Icons.Default.Cancel, contentDescription = null, tint = if (skill.isEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${skill.manifest.emoji} ${skill.manifest.name}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(skill.manifest.description.take(80), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("v${skill.manifest.version}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item { SectionHeader("Skill Market") }
        item {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = marketQuery, onValueChange = onMarketQueryChange, label = { Text(string("search")) }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(8.dp), singleLine = true)
                Spacer(modifier = Modifier.width(8.dp))
                Button(onClick = { if (marketQuery.isNotEmpty()) onSearchMarket(marketQuery) }, shape = RoundedCornerShape(8.dp)) {
                    Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        }
        items(marketResults.size) { index ->
            val item = marketResults[index]
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(item.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Row {
                            Icon(Icons.Default.StarOutline, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                            Text("${item.stars}", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Text(item.description.take(100), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${item.owner} · ${item.itemType.uppercase()}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { onInstallSkill(item.htmlUrl) }) { Text(string("install")) }
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(32.dp)) }
    }
}
