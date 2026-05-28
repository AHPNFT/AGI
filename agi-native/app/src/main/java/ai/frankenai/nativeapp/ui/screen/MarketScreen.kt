package ai.frankenai.nativeapp.ui.screen

import ai.frankenai.nativeapp.R
import ai.frankenai.nativeapp.agiDataStore
import ai.frankenai.nativeapp.market.MarketSearchService
import ai.frankenai.nativeapp.market.OnlineMarketItem
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Outbox
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Web
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Payment
import androidx.compose.material.icons.filled.Map
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import ai.frankenai.nativeapp.ui.theme.AGIAccent
import ai.frankenai.nativeapp.ui.theme.AGIPrimary
import ai.frankenai.nativeapp.ui.theme.AGISurface
import ai.frankenai.nativeapp.ui.theme.AGISurfaceVariant
import ai.frankenai.nativeapp.ui.theme.AGIText
import ai.frankenai.nativeapp.ui.theme.AGITextSecondary
import ai.frankenai.nativeapp.ui.theme.AGISuccess
import ai.frankenai.nativeapp.ui.theme.AGIWarning
import ai.frankenai.nativeapp.util.RuntimeLogger

enum class MarketTab(val labelResId: Int, val icon: ImageVector) {
    SKILLS(R.string.market_tab_skills, Icons.Filled.Extension),
    MCP(R.string.market_tab_mcp, Icons.Filled.Outbox),
    INTEGRATIONS(R.string.market_tab_integrations, Icons.Filled.Explore)
}

enum class MarketItemType { SKILL, MCP, AGENT, INTEGRATION }

data class MarketItemData(
    val id: String,
    val nameResId: Int,
    val descResId: Int,
    val icon: ImageVector,
    val githubUrl: String = "",
    val type: MarketItemType = MarketItemType.SKILL,
    val tags: List<Int> = emptyList(),
    val autoEnable: Boolean = false
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MarketScreen() {
    var selectedTab by remember { mutableStateOf(MarketTab.SKILLS) }
    var searchQuery by remember { mutableStateOf("") }
    var onlineResults by remember { mutableStateOf<List<OnlineMarketItem>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }
    var searchJob by remember { mutableStateOf<Job?>(null) }
    var filterPlatform by remember { mutableStateOf("android") }
    var selectedItemForDetail by remember { mutableStateOf<MarketItemData?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val currentPlatform = remember {
        when {
            Build.VERSION.SDK_INT > 0 -> "android"
            else -> "all"
        }
    }

    LaunchedEffect(filterPlatform) {
        if (filterPlatform.isEmpty()) filterPlatform = currentPlatform
    }

    Column(
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.market_title),
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = AGIPrimary,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    Icons.Filled.Search,
                    contentDescription = null,
                    tint = AGITextSecondary,
                    modifier = Modifier.size(24.dp).clickable {
                        searchQuery = if (searchQuery.isEmpty()) "search" else ""
                    }
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MarketTab.entries.forEach { tab ->
                    val isSelected = tab == selectedTab
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(80.dp)
                            .clickable { selectedTab = tab }
                            .padding(vertical = 4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isSelected) AGIPrimary.copy(alpha = 0.15f) else AGISurfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                tab.icon,
                                contentDescription = null,
                                tint = if (isSelected) AGIPrimary else AGITextSecondary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            stringResource(tab.labelResId),
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSelected) AGIPrimary else AGITextSecondary
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = AGISurfaceVariant, thickness = 1.dp)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)
        ) {
            if (searchQuery.isNotBlank() || onlineResults.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Search, contentDescription = null, tint = AGIPrimary, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            if (isSearching) stringResource(R.string.market_searching) else "${stringResource(R.string.market_online_results)} (${onlineResults.size})",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = AGIPrimary
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            PlatformChip(stringResource(R.string.market_platform_android), filterPlatform == "android") { filterPlatform = "android" }
                            PlatformChip(stringResource(R.string.market_platform_ios), filterPlatform == "ios") { filterPlatform = "ios" }
                            PlatformChip(stringResource(R.string.market_platform_all), filterPlatform == "all") { filterPlatform = "all" }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                if (isSearching) {
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = AGIPrimary, modifier = Modifier.size(32.dp))
                        }
                    }
                } else if (onlineResults.isEmpty()) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = AGISurface),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(Icons.Filled.Search, contentDescription = null, tint = AGITextSecondary, modifier = Modifier.size(32.dp))
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(stringResource(R.string.market_no_results), color = AGITextSecondary, fontSize = 14.sp)
                                Spacer(modifier = Modifier.height(12.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            val url = "https://github.com/search?q=${java.net.URLEncoder.encode(searchQuery, "UTF-8")}%20agi+skill&type=repositories"
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                        },
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Icon(Icons.Filled.Code, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(stringResource(R.string.market_source_github), fontSize = 12.sp)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val url = "https://clawhub.com/search?q=${java.net.URLEncoder.encode(searchQuery, "UTF-8")}"
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                        },
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Icon(Icons.Filled.Explore, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(stringResource(R.string.market_source_clawhub), fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val filteredResults = when (filterPlatform) {
                        "android" -> onlineResults.filter { it.isAndroidCompatible }
                        "ios" -> onlineResults.filter { it.isIosCompatible }
                        else -> onlineResults
                    }
                    items(filteredResults) { item ->
                        OnlineMarketItemCard(item)
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    if (filteredResults.size < onlineResults.size) {
                        item {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                "${onlineResults.size - filteredResults.size} items filtered out (not compatible with $filterPlatform)",
                                fontSize = 11.sp,
                                color = AGITextSecondary
                            )
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider(color = AGISurfaceVariant)
                    Spacer(modifier = Modifier.height(16.dp))

                    Text(stringResource(R.string.market_builtin), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = AGIText)
                    Spacer(modifier = Modifier.height(8.dp))
                }

                item {
                    when (selectedTab) {
                        MarketTab.SKILLS -> SkillsSection(onOpenDetail = { selectedItemForDetail = it })
                        MarketTab.MCP -> McpSection(onOpenDetail = { selectedItemForDetail = it })
                        MarketTab.INTEGRATIONS -> IntegrationsSection(onOpenDetail = { selectedItemForDetail = it })
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider(color = AGISurfaceVariant)
                    Spacer(modifier = Modifier.height(16.dp))

                    DeveloperCenterSection()
                }
            } else {
                item {
                    when (selectedTab) {
                        MarketTab.SKILLS -> SkillsSection(onOpenDetail = { selectedItemForDetail = it })
                        MarketTab.MCP -> McpSection(onOpenDetail = { selectedItemForDetail = it })
                        MarketTab.INTEGRATIONS -> IntegrationsSection(onOpenDetail = { selectedItemForDetail = it })
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(16.dp))
                    HorizontalDivider(color = AGISurfaceVariant)
                    Spacer(modifier = Modifier.height(16.dp))

                    DeveloperCenterSection()
                }
            }
        }
    }

    selectedItemForDetail?.let { item ->
        MarketItemDetailDialog(
            item = item,
            onDismiss = { selectedItemForDetail = null }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MarketItemDetailDialog(item: MarketItemData, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val installedKey = when (item.type) {
        MarketItemType.MCP -> stringSetPreferencesKey("installed_mcps")
        MarketItemType.AGENT -> stringSetPreferencesKey("installed_agents")
        MarketItemType.INTEGRATION -> stringSetPreferencesKey("installed_integrations")
        else -> stringSetPreferencesKey("installed_skills")
    }
    val installedItems by context.agiDataStore.data
        .map { prefs -> prefs[installedKey] ?: emptySet() }
        .collectAsState(initial = emptySet())
    val isInstalled = installedItems.any { it.startsWith("${item.id}|") }
    var isInstalling by remember { mutableStateOf(false) }
    var installProgress by remember { mutableStateOf(0f) }

    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = AGISurface)
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(AGIPrimary.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(item.icon, contentDescription = null, tint = AGIPrimary, modifier = Modifier.size(26.dp))
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(item.nameResId), color = AGIText, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        val typeLabel = when (item.type) {
                            MarketItemType.MCP -> "MCP"
                            MarketItemType.AGENT -> "Agent"
                            MarketItemType.INTEGRATION -> "Integration"
                            else -> "Skill"
                        }
                        Text(typeLabel, color = AGIPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = null, tint = AGITextSecondary)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text(stringResource(item.descResId), color = AGITextSecondary, fontSize = 13.sp, lineHeight = 18.sp)

                if (item.tags.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        item.tags.take(4).forEach { tagRes ->
                            Box(
                                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(AGISurfaceVariant).padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(stringResource(tagRes), fontSize = 10.sp, color = AGITextSecondary)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                if (isInstalling) {
                    LinearProgressIndicator(
                        progress = { installProgress },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                        color = AGIPrimary,
                        trackColor = AGISurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(stringResource(R.string.installing_progress, (installProgress * 100).toInt()), color = AGIPrimary, fontSize = 12.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
                } else if (isInstalled) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                scope.launch(Dispatchers.IO) {
                                    RuntimeLogger.i("Market", "Uninstalling item: ${item.id}")
                                    val toolDir = File(context.filesDir, when (item.type) {
                                        MarketItemType.MCP -> "mcps"
                                        MarketItemType.AGENT -> "agents"
                                        MarketItemType.INTEGRATION -> "integrations"
                                        else -> "skills"
                                    })
                                    File(toolDir, item.id).deleteRecursively()
                                    context.agiDataStore.edit { prefs ->
                                        val current = prefs[installedKey] ?: emptySet()
                                        prefs[installedKey] = current.filter { !it.startsWith("${item.id}|") }.toSet()
                                    }
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AGIWarning),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.uninstall_btn), fontSize = 13.sp)
                        }
                    }
                } else {
                    Button(
                        onClick = {
                            scope.launch {
                                isInstalling = true
                                installProgress = 0f
                                RuntimeLogger.i("Market", "Installing item: ${item.id}")
                                try {
                                    withContext(Dispatchers.IO) {
                                        val toolDir = File(context.filesDir, when (item.type) {
                                            MarketItemType.MCP -> "mcps"
                                            MarketItemType.AGENT -> "agents"
                                            MarketItemType.INTEGRATION -> "integrations"
                                            else -> "skills"
                                        })
                                        val localDir = File(toolDir, item.id)
                                        localDir.mkdirs()

                                        val manifestJson = """{"id":"${item.id}","name":"${context.getString(item.nameResId)}","description":"${context.getString(item.descResId)}","category":"${item.type.name.lowercase()}","triggerKeywords":["${context.getString(item.nameResId).lowercase()}"],"tools":[{"name":"${item.id}_execute","description":"Execute ${item.id} skill","handler":"intent://${item.githubUrl}"}],"platforms":["android"],"version":"1.0.0"}"""
                                        File(localDir, "manifest.json").writeText(manifestJson)
                                        installProgress = 0.3f

                                        val rawUrl = item.githubUrl
                                            .replace("github.com", "raw.githubusercontent.com")
                                            .replace("/tree/main", "/main")
                                            .replace("/tree/master", "/master")
                                        val branch = if (rawUrl.contains("/main/")) "main" else "master"
                                        val baseUrl = if (rawUrl.contains("/$branch/")) {
                                            rawUrl.substringBeforeLast("/$branch/") + "/$branch"
                                        } else {
                                            "$rawUrl/$branch"
                                        }

                                        val configFiles = listOf("mcp.json", "config.json", "README.md")
                                        var downloaded = 0
                                        val total = configFiles.size
                                        for (fileName in configFiles) {
                                            try {
                                                val fileUrl = "$baseUrl/$fileName"
                                                val conn = URL(fileUrl).openConnection() as HttpURLConnection
                                                conn.connectTimeout = 5000
                                                conn.readTimeout = 5000
                                                if (conn.responseCode == 200) {
                                                    val content = conn.inputStream.bufferedReader().readText()
                                                    File(localDir, fileName).writeText(content)
                                                }
                                                conn.disconnect()
                                            } catch (_: Exception) { }
                                            downloaded++
                                            installProgress = 0.3f + 0.7f * downloaded.toFloat() / total.toFloat()
                                        }

                                        val entry = "${item.id}|${item.githubUrl}|${context.getString(item.nameResId)}"
                                        context.agiDataStore.edit { prefs ->
                                            val current = prefs[installedKey] ?: emptySet()
                                            prefs[installedKey] = current + entry
                                        }
                                        RuntimeLogger.i("Market", "Installed item: ${item.id}")
                                    }
                                } catch (e: Exception) {
                                    if (e is CancellationException) throw e
                                    RuntimeLogger.e("Market", "Install failed for ${item.id}: ${e.message}")
                                    withContext(Dispatchers.IO) {
                                        val toolDir = File(context.filesDir, when (item.type) {
                                            MarketItemType.MCP -> "mcps"
                                            MarketItemType.AGENT -> "agents"
                                            MarketItemType.INTEGRATION -> "integrations"
                                            else -> "skills"
                                        })
                                        File(toolDir, item.id).deleteRecursively()
                                    }
                                } finally {
                                    isInstalling = false
                                    installProgress = 0f
                                }
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.install_btn), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun PlatformChip(label: String, selected: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (selected) AGIPrimary.copy(alpha = 0.1f) else Color.Transparent,
            contentColor = if (selected) AGIPrimary else AGITextSecondary
        ),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp),
        border = if (selected) androidx.compose.foundation.BorderStroke(1.dp, AGIPrimary)
        else androidx.compose.foundation.BorderStroke(1.dp, AGISurfaceVariant)
    ) {
        if (label == stringResource(R.string.market_platform_android)) Icon(Icons.Filled.PhoneAndroid, contentDescription = null, modifier = Modifier.size(12.dp))
        Text(label, fontSize = 10.sp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OnlineMarketItemCard(item: OnlineMarketItem) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isInstalling by remember { mutableStateOf(false) }
    var installProgress by remember { mutableStateOf(0f) }

    val installedKey = when (item.displayType) {
        "MCP" -> stringSetPreferencesKey("installed_mcps")
        "Agent" -> stringSetPreferencesKey("installed_agents")
        "Integration" -> stringSetPreferencesKey("installed_integrations")
        else -> stringSetPreferencesKey("installed_skills")
    }

    val installedItems by context.agiDataStore.data
        .map { prefs -> prefs[installedKey] ?: emptySet() }
        .collectAsState(initial = emptySet())
    val isInstalled = installedItems.any { it.startsWith("${item.id}|") }

    val toolDir = File(context.filesDir, when (item.displayType) {
        "MCP" -> "mcps"
        "Agent" -> "agents"
        "Integration" -> "integrations"
        else -> "skills"
    })
    val localDir = File(toolDir, item.id)

    val typeIcon = when (item.displayType) {
        "MCP" -> Icons.Filled.Outbox
        "Agent" -> Icons.Filled.AutoAwesome
        "Integration" -> Icons.Filled.Explore
        else -> Icons.Filled.Extension
    }
    val typeColor = when (item.displayType) {
        "MCP" -> AGIAccent
        "Agent" -> AGIPrimary
        "Integration" -> AGISuccess
        else -> AGIAccent
    }

    val platformLabel = when {
        item.platforms.isEmpty() || item.platforms.contains("all") -> stringResource(R.string.market_platform_all)
        item.platforms.contains("android") && item.platforms.contains("ios") -> stringResource(R.string.market_platform_android_ios)
        item.platforms.contains("android") -> stringResource(R.string.market_platform_android)
        item.platforms.contains("ios") -> stringResource(R.string.market_platform_ios)
        else -> item.platforms.joinToString("/")
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isInstalled) AGISuccess.copy(alpha = 0.08f) else AGISurface
        ),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(typeColor.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(typeIcon, contentDescription = null, tint = typeColor, modifier = Modifier.size(22.dp))
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(item.name, color = AGIText, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(typeColor.copy(alpha = 0.15f))
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        ) {
                            Text(item.displayType, fontSize = 9.sp, color = typeColor, fontWeight = FontWeight.Bold)
                        }
                        if (isInstalled) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = AGISuccess, modifier = Modifier.size(14.dp))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (item.owner.isNotEmpty()) {
                            Text(item.owner, color = AGITextSecondary, fontSize = 11.sp)
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        if (item.stars > 0) {
                            Icon(Icons.Filled.Star, contentDescription = null, tint = AGIWarning, modifier = Modifier.size(12.dp))
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(if (item.stars >= 1000) "${item.stars / 1000}k" else item.stars.toString(), color = AGITextSecondary, fontSize = 11.sp)
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        if (item.language.isNotEmpty()) {
                            Icon(Icons.Filled.Code, contentDescription = null, tint = AGITextSecondary, modifier = Modifier.size(10.dp))
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(item.language, color = AGITextSecondary, fontSize = 11.sp)
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Icon(Icons.Filled.PhoneAndroid, contentDescription = null, tint = if (item.isAndroidCompatible) AGISuccess else AGIWarning, modifier = Modifier.size(10.dp))
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(platformLabel, color = if (item.isAndroidCompatible) AGISuccess else AGIWarning, fontSize = 10.sp)
                    }
                }
            }

            if (item.description.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(item.description, color = AGITextSecondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }

            if (item.topics.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    item.topics.take(5).forEach { topic ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(AGISurfaceVariant)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(topic, fontSize = 10.sp, color = AGITextSecondary)
                        }
                    }
                    if (item.topics.size > 5) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(AGISurfaceVariant)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text("+${item.topics.size - 5}", fontSize = 10.sp, color = AGITextSecondary)
                        }
                    }
                }
            }

            if (isInstalling) {
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { installProgress },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                    color = AGIPrimary,
                    trackColor = AGISurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    item.source.replaceFirstChar { it.uppercase() },
                    fontSize = 10.sp,
                    color = AGITextSecondary,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.htmlUrl)))
                    },
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(12.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.market_view), fontSize = 11.sp)
                }
                Spacer(modifier = Modifier.width(8.dp))
                if (isInstalled) {
                    OutlinedButton(
                        onClick = {
                            scope.launch(Dispatchers.IO) {
                                RuntimeLogger.i("Market", "Uninstalling online item: ${item.name} (${item.id})")
                                ai.frankenai.nativeapp.agent.skills.SkillInstaller.uninstallSkill(item.id)
                                localDir.deleteRecursively()
                                context.agiDataStore.edit { prefs ->
                                    val current = prefs[installedKey] ?: emptySet()
                                    prefs[installedKey] = current.filter { !it.startsWith("${item.id}|") }.toSet()
                                }
                            }
                        },
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AGIWarning),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(stringResource(R.string.uninstall_btn), fontSize = 11.sp)
                    }
                } else {
                    Button(
                        onClick = {
                            scope.launch {
                                isInstalling = true
                                installProgress = 0f
                                RuntimeLogger.i("Market", "Installing online item: ${item.name} (${item.id}) from ${item.source}")
                                try {
                                    installProgress = 0.2f
                                    val result = if (item.source == "clawhub") {
                                        ai.frankenai.nativeapp.agent.skills.SkillInstaller.installFromClawHub(item.id)
                                    } else {
                                        ai.frankenai.nativeapp.agent.skills.SkillInstaller.installFromGitHub(item.htmlUrl)
                                    }
                                    installProgress = 0.9f

                                    if (result.success) {
                                        val entry = "${item.id}|${item.htmlUrl}|${item.name}"
                                        context.agiDataStore.edit { prefs ->
                                            val current = prefs[installedKey] ?: emptySet()
                                            prefs[installedKey] = current + entry
                                        }
                                        RuntimeLogger.i("Market", "Installed: ${result.message}")
                                    } else {
                                        RuntimeLogger.e("Market", "Install failed: ${result.message}")
                                    }
                                } catch (e: Exception) {
                                    if (e is CancellationException) throw e
                                    RuntimeLogger.e("Market", "Install failed for ${item.name}: ${e.message}")
                                } finally {
                                    isInstalling = false
                                    installProgress = 0f
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (!item.isAndroidCompatible) AGIWarning.copy(alpha = 0.5f) else AGIPrimary
                        ),
                        shape = RoundedCornerShape(8.dp),
                        enabled = !isInstalling,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        if (isInstalling) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = Color.White)
                        } else {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(14.dp))
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (isInstalling) "" else stringResource(R.string.install_btn), fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SkillsSection(onOpenDetail: (MarketItemData) -> Unit) {
    SectionHeader(R.string.market_skills_title, R.string.market_skills_desc, Icons.Filled.Extension)

    Spacer(modifier = Modifier.height(12.dp))

    val skills = listOf(
        MarketItemData("phone_control", R.string.skill_phone_control, R.string.skill_phone_control_desc, Icons.Filled.Devices, "https://github.com/nicepkg/aide", type = MarketItemType.SKILL, tags = listOf(R.string.tag_automation, R.string.tag_system), autoEnable = true),
        MarketItemData("voice_assistant", R.string.skill_voice_assistant, R.string.skill_voice_assistant_desc, Icons.Filled.Mic, "https://github.com/nicepkg/aide", type = MarketItemType.SKILL, tags = listOf(R.string.tag_voice, R.string.tag_automation), autoEnable = true),
        MarketItemData("web_search", R.string.skill_web_search, R.string.skill_web_search_desc, Icons.Filled.Web, "https://github.com/AssassinGuo/Crawl4AI", type = MarketItemType.SKILL, tags = listOf(R.string.tag_search, R.string.tag_web)),
        MarketItemData("file_manager", R.string.skill_file_manager, R.string.skill_file_manager_desc, Icons.Filled.Folder, "https://github.com/nicepkg/aide", type = MarketItemType.SKILL, tags = listOf(R.string.tag_file, R.string.tag_system)),
        MarketItemData("camera_vision", R.string.skill_camera_vision, R.string.skill_camera_vision_desc, Icons.Filled.CameraAlt, "https://github.com/nicepkg/aide", type = MarketItemType.SKILL, tags = listOf(R.string.tag_camera, R.string.tag_ai)),
        MarketItemData("location", R.string.skill_location, R.string.skill_location_desc, Icons.Filled.LocationOn, "https://github.com/nicepkg/aide", type = MarketItemType.SKILL, tags = listOf(R.string.tag_location, R.string.tag_system)),
        MarketItemData("notification", R.string.skill_notification, R.string.skill_notification_desc, Icons.Filled.Notifications, "https://github.com/nicepkg/aide", type = MarketItemType.SKILL, tags = listOf(R.string.tag_system, R.string.tag_automation)),
        MarketItemData("contacts", R.string.skill_contacts, R.string.skill_contacts_desc, Icons.Filled.Contacts, "https://github.com/nicepkg/aide", type = MarketItemType.SKILL, tags = listOf(R.string.tag_system, R.string.tag_communication)),
        MarketItemData("calendar", R.string.skill_calendar, R.string.skill_calendar_desc, Icons.Filled.CalendarToday, "https://github.com/nicepkg/aide", type = MarketItemType.SKILL, tags = listOf(R.string.tag_system, R.string.tag_productivity)),
        MarketItemData("screenshot_ocr", R.string.skill_screenshot_ocr, R.string.skill_screenshot_ocr_desc, Icons.Filled.DocumentScanner, "https://github.com/nicepkg/aide", type = MarketItemType.SKILL, tags = listOf(R.string.tag_camera, R.string.tag_ai)),
        MarketItemData("translate", R.string.skill_translate, R.string.skill_translate_desc, Icons.Filled.Translate, "https://github.com/nicepkg/aide", type = MarketItemType.SKILL, tags = listOf(R.string.tag_ai, R.string.tag_productivity)),
        MarketItemData("pdf_skill", R.string.skill_pdf, R.string.skill_pdf_desc, Icons.Filled.Description, "https://github.com/nicepkg/aide", type = MarketItemType.SKILL, tags = listOf(R.string.tag_document), autoEnable = true),
        MarketItemData("docx_skill", R.string.skill_docx, R.string.skill_docx_desc, Icons.Filled.Description, "https://github.com/nicepkg/aide", type = MarketItemType.SKILL, tags = listOf(R.string.tag_document), autoEnable = true),
        MarketItemData("xlsx_skill", R.string.skill_xlsx, R.string.skill_xlsx_desc, Icons.Filled.TableChart, "https://github.com/nicepkg/aide", type = MarketItemType.SKILL, tags = listOf(R.string.tag_document), autoEnable = true),
        MarketItemData("clipboard", R.string.skill_clipboard, R.string.skill_clipboard_desc, Icons.Filled.ContentPaste, "https://github.com/nicepkg/aide", type = MarketItemType.SKILL, tags = listOf(R.string.tag_system, R.string.tag_productivity)),
        MarketItemData("battery_saver", R.string.skill_battery_saver, R.string.skill_battery_saver_desc, Icons.Filled.BatterySaver, "https://github.com/nicepkg/aide", type = MarketItemType.SKILL, tags = listOf(R.string.tag_system, R.string.tag_automation))
    )

    val context = LocalContext.current
    val installedKey = stringSetPreferencesKey("installed_skills")
    val installedItems by context.agiDataStore.data
        .map { prefs -> prefs[installedKey] ?: emptySet() }
        .collectAsState(initial = emptySet())

    val columns = 4
    val rows = (skills.size + columns - 1) / columns

    for (rowIndex in 0 until rows) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            for (colIndex in 0 until columns) {
                val itemIndex = rowIndex * columns + colIndex
                if (itemIndex < skills.size) {
                    val item = skills[itemIndex]
                    GridMarketItem(item, false, onOpenDetail)
                } else {
                    Spacer(modifier = Modifier.width(1.dp))
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }

    val localSkillInfos = remember {
        val skillsDir = ai.frankenai.nativeapp.util.WorkspaceManager.getSkillsDir()
            ?: java.io.File(context.filesDir, "skills")
        ai.frankenai.nativeapp.agent.skills.SkillLoader(skillsDir).getAllSkillInfos()
    }

    if (localSkillInfos.isNotEmpty()) {
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.Terminal, contentDescription = null, tint = AGIPrimary, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("本地工作区技�?, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = AGIText)
            Spacer(modifier = Modifier.width(8.dp))
            Text("${localSkillInfos.size}�?, fontSize = 12.sp, color = AGITextSecondary)
        }
        Spacer(modifier = Modifier.height(8.dp))

        localSkillInfos.forEach { info ->
            var currentEnabled by remember { mutableStateOf(info.isEnabled) }

            val statusColor = when {
                info.compatibility == ai.frankenai.nativeapp.agent.skills.SkillCompatibility.NEEDS_CLOUD_API -> AGIWarning
                info.compatibility == ai.frankenai.nativeapp.agent.skills.SkillCompatibility.NEEDS_TERMUX -> AGIAccent
                currentEnabled -> AGISuccess
                else -> AGIPrimary
            }
            val statusText = when (info.compatibility) {
                ai.frankenai.nativeapp.agent.skills.SkillCompatibility.FULL -> if (info.isInstructionOnly) "指令技�? else "工具技�?
                ai.frankenai.nativeapp.agent.skills.SkillCompatibility.NEEDS_TERMUX -> "需Termux"
                ai.frankenai.nativeapp.agent.skills.SkillCompatibility.NEEDS_CLOUD_API -> "需云端API"
                ai.frankenai.nativeapp.agent.skills.SkillCompatibility.INCOMPATIBLE -> "不兼�?
            }

            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (currentEnabled && info.compatibility == ai.frankenai.nativeapp.agent.skills.SkillCompatibility.FULL)
                        AGISuccess.copy(alpha = 0.06f)
                    else if (info.compatibility == ai.frankenai.nativeapp.agent.skills.SkillCompatibility.NEEDS_CLOUD_API)
                        AGIWarning.copy(alpha = 0.04f)
                    else AGISurface
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(statusColor.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (info.manifest.emoji.isNotBlank()) info.manifest.emoji else info.manifest.name.take(1).uppercase(),
                            fontSize = 16.sp, fontWeight = FontWeight.Bold, color = statusColor
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(info.manifest.name, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = AGIText)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(statusText, fontSize = 9.sp, color = statusColor,
                                modifier = Modifier
                                    .background(statusColor.copy(alpha = 0.1f), RoundedCornerShape(4.dp))
                                    .padding(horizontal = 4.dp, vertical = 1.dp))
                        }
                        Text(
                            info.manifest.description,
                            fontSize = 11.sp,
                            color = if (info.compatibility == ai.frankenai.nativeapp.agent.skills.SkillCompatibility.NEEDS_CLOUD_API) AGIWarning else AGITextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (info.compatibility != ai.frankenai.nativeapp.agent.skills.SkillCompatibility.INCOMPATIBLE) {
                        Switch(
                            checked = currentEnabled,
                            onCheckedChange = { enable ->
                                currentEnabled = enable
                                val enabledFile = java.io.File(info.dir, "enabled")
                                if (enable) enabledFile.writeText("") else enabledFile.delete()
                            },
                            modifier = Modifier.height(24.dp),
                            colors = SwitchDefaults.colors(checkedTrackColor = AGISuccess)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GridMarketItem(item: MarketItemData, isInstalled: Boolean, onOpenDetail: (MarketItemData) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val installedKey = when (item.type) {
        MarketItemType.MCP -> stringSetPreferencesKey("installed_mcps")
        MarketItemType.AGENT -> stringSetPreferencesKey("installed_agents")
        MarketItemType.INTEGRATION -> stringSetPreferencesKey("installed_integrations")
        else -> stringSetPreferencesKey("installed_skills")
    }
    val installedItems by context.agiDataStore.data
        .map { prefs -> prefs[installedKey] ?: emptySet() }
        .collectAsState(initial = emptySet())
    val isActuallyInstalled = installedItems.any { it.startsWith("${item.id}|") }
    var isInstalling by remember { mutableStateOf(false) }
    var installProgress by remember { mutableStateOf(0f) }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(72.dp)
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(AGISurfaceVariant)
                .clickable { onOpenDetail(item) },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                item.icon,
                contentDescription = null,
                tint = AGIPrimary,
                modifier = Modifier.size(28.dp)
            )
            if (isActuallyInstalled) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(AGISuccess),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            stringResource(item.nameResId),
            fontSize = 11.sp,
            color = AGIText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(72.dp)
        )
        Spacer(modifier = Modifier.height(2.dp))
        if (isInstalling) {
            LinearProgressIndicator(
                progress = { installProgress },
                modifier = Modifier.width(60.dp).height(3.dp),
                color = AGIPrimary,
                trackColor = AGISurfaceVariant
            )
        } else if (isActuallyInstalled) {
            Text(
                stringResource(R.string.installed),
                fontSize = 9.sp,
                color = AGISuccess,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(72.dp)
            )
        } else {
            Text(
                stringResource(R.string.install_btn),
                fontSize = 9.sp,
                color = AGIPrimary,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .width(72.dp)
                    .clickable {
                        scope.launch {
                            isInstalling = true
                            installProgress = 0f
                            RuntimeLogger.i("Market", "Installing grid item: ${item.id}")
                            try {
                                withContext(Dispatchers.IO) {
                                    val toolDir = File(context.filesDir, when (item.type) {
                                        MarketItemType.MCP -> "mcps"
                                        MarketItemType.AGENT -> "agents"
                                        MarketItemType.INTEGRATION -> "integrations"
                                        else -> "skills"
                                    })
                                    val localDir = File(toolDir, item.id)
                                    localDir.mkdirs()

                                    val manifestJson = """{"id":"${item.id}","name":"${context.getString(item.nameResId)}","description":"${context.getString(item.descResId)}","category":"${item.type.name.lowercase()}","triggerKeywords":["${context.getString(item.nameResId).lowercase()}"],"tools":[{"name":"${item.id}_execute","description":"Execute ${item.id} skill","handler":"intent://${item.githubUrl}"}],"platforms":["android"],"version":"1.0.0"}"""
                                    File(localDir, "manifest.json").writeText(manifestJson)
                                    installProgress = 0.5f

                                    val configFiles = listOf("mcp.json", "config.json", "README.md")
                                    var downloaded = 0
                                    val total = configFiles.size
                                    for (fileName in configFiles) {
                                        try {
                                            val rawUrl = item.githubUrl
                                                .replace("github.com", "raw.githubusercontent.com")
                                                .replace("/tree/main", "/main")
                                                .replace("/tree/master", "/master")
                                            val branch = if (rawUrl.contains("/main/")) "main" else "master"
                                            val baseUrl = if (rawUrl.contains("/$branch/")) {
                                                rawUrl.substringBeforeLast("/$branch/") + "/$branch"
                                            } else {
                                                "$rawUrl/$branch"
                                            }
                                            val fileUrl = "$baseUrl/$fileName"
                                            val conn = URL(fileUrl).openConnection() as HttpURLConnection
                                            conn.connectTimeout = 5000
                                            conn.readTimeout = 5000
                                            if (conn.responseCode == 200) {
                                                val content = conn.inputStream.bufferedReader().readText()
                                                File(localDir, fileName).writeText(content)
                                            }
                                            conn.disconnect()
                                        } catch (_: Exception) { }
                                        downloaded++
                                        installProgress = 0.5f + 0.5f * downloaded.toFloat() / total.toFloat()
                                    }

                                    val entry = "${item.id}|${item.githubUrl}|${context.getString(item.nameResId)}"
                                    context.agiDataStore.edit { prefs ->
                                        val current = prefs[installedKey] ?: emptySet()
                                        prefs[installedKey] = current + entry
                                    }
                                    RuntimeLogger.i("Market", "Installed grid item: ${item.id}")
                                }
                            } catch (e: Exception) {
                                if (e is CancellationException) throw e
                                RuntimeLogger.e("Market", "Install failed for ${item.id}: ${e.message}")
                                withContext(Dispatchers.IO) {
                                    val toolDir = File(context.filesDir, when (item.type) {
                                        MarketItemType.MCP -> "mcps"
                                        MarketItemType.AGENT -> "agents"
                                        MarketItemType.INTEGRATION -> "integrations"
                                        else -> "skills"
                                    })
                                    File(toolDir, item.id).deleteRecursively()
                                }
                            } finally {
                                isInstalling = false
                                installProgress = 0f
                            }
                        }
                    }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun McpSection(onOpenDetail: (MarketItemData) -> Unit) {
    SectionHeader(R.string.market_mcp_title, R.string.market_mcp_desc, Icons.Filled.Outbox)

    Spacer(modifier = Modifier.height(12.dp))

    val mcps = listOf(
        MarketItemData("mcp_filesystem", R.string.mcp_filesystem, R.string.mcp_filesystem_desc, Icons.Filled.Storage, "https://github.com/modelcontextprotocol/servers/tree/main/src/filesystem", type = MarketItemType.MCP, tags = listOf(R.string.tag_file, R.string.tag_system), autoEnable = true),
        MarketItemData("mcp_web_browser", R.string.mcp_web_browser, R.string.mcp_web_browser_desc, Icons.Filled.Public, "https://github.com/modelcontextprotocol/servers/tree/main/src/puppeteer", type = MarketItemType.MCP, tags = listOf(R.string.tag_web, R.string.tag_browser)),
        MarketItemData("mcp_app_launcher", R.string.mcp_app_launcher, R.string.mcp_app_launcher_desc, Icons.Filled.PlayArrow, "https://github.com/nicepkg/aide", type = MarketItemType.MCP, tags = listOf(R.string.tag_system, R.string.tag_automation)),
        MarketItemData("mcp_share", R.string.mcp_share, R.string.mcp_share_desc, Icons.Filled.Share, "https://github.com/nicepkg/aide", type = MarketItemType.MCP, tags = listOf(R.string.tag_system, R.string.tag_communication)),
        MarketItemData("mcp_media", R.string.mcp_media, R.string.mcp_media_desc, Icons.Filled.Mic, "https://github.com/nicepkg/aide", type = MarketItemType.MCP, tags = listOf(R.string.tag_system, R.string.tag_media))
    )

    val context = LocalContext.current
    val installedKey = stringSetPreferencesKey("installed_mcps")
    val installedItems by context.agiDataStore.data
        .map { prefs -> prefs[installedKey] ?: emptySet() }
        .collectAsState(initial = emptySet())

    val columns = 4
    val rows = (mcps.size + columns - 1) / columns

    for (rowIndex in 0 until rows) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            for (colIndex in 0 until columns) {
                val itemIndex = rowIndex * columns + colIndex
                if (itemIndex < mcps.size) {
                    val item = mcps[itemIndex]
                    GridMarketItem(item, false, onOpenDetail)
                } else {
                    Spacer(modifier = Modifier.width(1.dp))
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }

    Spacer(modifier = Modifier.height(12.dp))

    ComingSoonCard(R.string.market_mcp_coming)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IntegrationsSection(onOpenDetail: (MarketItemData) -> Unit) {
    SectionHeader(R.string.market_integrations_title, R.string.market_integrations_desc, Icons.Filled.Explore)

    Spacer(modifier = Modifier.height(12.dp))

    val integrations = listOf(
        MarketItemData("int_browser", R.string.int_browser, R.string.int_browser_desc, Icons.Filled.Language, "https://github.com/nicepkg/aide", type = MarketItemType.INTEGRATION, tags = listOf(R.string.tag_web, R.string.tag_automation)),
        MarketItemData("int_wechat", R.string.int_wechat, R.string.int_wechat_desc, Icons.Filled.Chat, "https://github.com/nicepkg/aide", type = MarketItemType.INTEGRATION, tags = listOf(R.string.tag_communication, R.string.tag_automation)),
        MarketItemData("int_alipay", R.string.int_alipay, R.string.int_alipay_desc, Icons.Filled.Payment, "https://github.com/nicepkg/aide", type = MarketItemType.INTEGRATION, tags = listOf(R.string.tag_automation, R.string.tag_productivity)),
        MarketItemData("int_maps", R.string.int_maps, R.string.int_maps_desc, Icons.Filled.Map, "https://github.com/nicepkg/aide", type = MarketItemType.INTEGRATION, tags = listOf(R.string.tag_location, R.string.tag_navigation))
    )

    val context = LocalContext.current
    val installedKey = stringSetPreferencesKey("installed_integrations")
    val installedItems by context.agiDataStore.data
        .map { prefs -> prefs[installedKey] ?: emptySet() }
        .collectAsState(initial = emptySet())

    val columns = 4
    val rows = (integrations.size + columns - 1) / columns

    for (rowIndex in 0 until rows) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            for (colIndex in 0 until columns) {
                val itemIndex = rowIndex * columns + colIndex
                if (itemIndex < integrations.size) {
                    val item = integrations[itemIndex]
                    GridMarketItem(item, false, onOpenDetail)
                } else {
                    Spacer(modifier = Modifier.width(1.dp))
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun SectionHeader(titleResId: Int, descResId: Int, icon: ImageVector) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(AGIPrimary.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = AGIPrimary, modifier = Modifier.size(18.dp))
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column {
            Text(stringResource(titleResId), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = AGIText)
            Text(stringResource(descResId), fontSize = 12.sp, color = AGITextSecondary)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MarketItemCard(
    item: MarketItemData
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var isInstalling by remember { mutableStateOf(false) }
    var installProgress by remember { mutableStateOf(0f) }

    val installedKey = when (item.type) {
        MarketItemType.SKILL -> stringSetPreferencesKey("installed_skills")
        MarketItemType.MCP -> stringSetPreferencesKey("installed_mcps")
        MarketItemType.AGENT -> stringSetPreferencesKey("installed_agents")
        MarketItemType.INTEGRATION -> stringSetPreferencesKey("installed_integrations")
    }

    val installedItems by context.agiDataStore.data
        .map { prefs -> prefs[installedKey] ?: emptySet() }
        .collectAsState(initial = emptySet())

    val isInstalled = installedItems.any { it.startsWith("${item.id}|") }

    val disabledKey = stringSetPreferencesKey("disabled_items")
    val disabledItems by context.agiDataStore.data
        .map { prefs -> prefs[disabledKey] ?: emptySet() }
        .collectAsState(initial = emptySet())
    val isEnabled = !disabledItems.contains(item.id)

    val toolDir = File(context.filesDir, when (item.type) {
        MarketItemType.SKILL -> "skills"
        MarketItemType.MCP -> "mcps"
        MarketItemType.AGENT -> "agents"
        MarketItemType.INTEGRATION -> "integrations"
    })
    val localDir = File(toolDir, item.id)
    val isDownloaded = localDir.exists() && localDir.isDirectory && localDir.listFiles()?.isNotEmpty() == true

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = when {
                isInstalled && isDownloaded && isEnabled -> AGISuccess.copy(alpha = 0.08f)
                isInstalled && isDownloaded && !isEnabled -> AGIWarning.copy(alpha = 0.06f)
                else -> AGISurface
            }
        ),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isInstalled && isDownloaded && isEnabled -> AGISuccess.copy(alpha = 0.15f)
                                isInstalled && isDownloaded && !isEnabled -> AGIWarning.copy(alpha = 0.15f)
                                else -> AGIAccent.copy(alpha = 0.15f)
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        item.icon,
                        contentDescription = null,
                        tint = when {
                            isInstalled && isDownloaded && isEnabled -> AGISuccess
                            isInstalled && isDownloaded && !isEnabled -> AGIWarning
                            else -> AGIAccent
                        },
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(item.nameResId), color = AGIText, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        if (isInstalled && isDownloaded && isEnabled) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.installed_label), color = AGISuccess, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        if (isInstalled && isDownloaded && !isEnabled) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.disabled_label), color = AGIWarning, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        if (item.autoEnable && !isInstalled) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.auto_enable_label), color = AGIAccent, fontSize = 10.sp, fontWeight = FontWeight.Normal)
                        }
                    }
                    Text(stringResource(item.descResId), color = AGITextSecondary, fontSize = 12.sp)
                }
                if (isInstalled && isDownloaded) {
                    Switch(
                        checked = isEnabled,
                        onCheckedChange = { enabled ->
                            scope.launch(Dispatchers.IO) {
                                context.agiDataStore.edit { prefs ->
                                    val current = prefs[disabledKey] ?: emptySet()
                                    prefs[disabledKey] = if (enabled) current - item.id else current + item.id
                                }
                            }
                        },
                        modifier = Modifier.height(24.dp),
                        colors = SwitchDefaults.colors(
                            checkedTrackColor = AGISuccess,
                            checkedThumbColor = Color.White,
                            uncheckedTrackColor = AGIWarning.copy(alpha = 0.5f),
                            uncheckedThumbColor = Color.White
                        )
                    )
                }
            }

            if (item.tags.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    item.tags.forEach { tagResId ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(AGISurfaceVariant)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(stringResource(tagResId), fontSize = 10.sp, color = AGITextSecondary)
                        }
                    }
                }
            }

            if (isInstalling) {
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { installProgress },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                    color = AGIPrimary,
                    trackColor = AGISurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                if (isInstalled && isDownloaded) {
                    OutlinedButton(
                        onClick = {
                            scope.launch(Dispatchers.IO) {
                                RuntimeLogger.i("Market", "Uninstalling built-in: ${item.id}")
                                localDir.deleteRecursively()
                                context.agiDataStore.edit { prefs ->
                                    val current = prefs[installedKey] ?: emptySet()
                                    prefs[installedKey] = current.filter { !it.startsWith("${item.id}|") }.toSet()
                                }
                            }
                        },
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AGIWarning)
                    ) {
                        Text(stringResource(R.string.uninstall_btn), fontSize = 11.sp)
                    }
                } else {
                    Button(
                        onClick = {
                            scope.launch {
                                isInstalling = true
                                installProgress = 0f
                                try {
                                    withContext(Dispatchers.IO) {
                                        localDir.mkdirs()
                                        val skillJson = """{"id":"${item.id}","name":"${context.getString(item.nameResId)}","description":"${context.getString(item.descResId)}","type":"${item.type.name.lowercase()}","tags":[],"autoEnable":${item.autoEnable},"version":"1.0.0"}"""
                                        File(localDir, "skill.json").writeText(skillJson)
                                        installProgress = 0.3f

                                        val rawUrl = item.githubUrl
                                            .replace("github.com", "raw.githubusercontent.com")
                                            .replace("/tree/main", "/main")
                                            .replace("/tree/master", "/master")
                                        val branch = if (rawUrl.contains("/main/")) "main" else "master"
                                        val baseUrl = if (rawUrl.contains("/$branch/")) {
                                            rawUrl.substringBeforeLast("/$branch/") + "/$branch"
                                        } else {
                                            "$rawUrl/$branch"
                                        }

                                        val configFiles = listOf("mcp.json", "config.json", "manifest.json", "README.md")
                                        var downloaded = 0
                                        val total = configFiles.size

                                        for (fileName in configFiles) {
                                            try {
                                                val fileUrl = "$baseUrl/$fileName"
                                                val conn = URL(fileUrl).openConnection() as HttpURLConnection
                                                conn.connectTimeout = 5000
                                                conn.readTimeout = 5000
                                                conn.setRequestProperty("Accept", "application/json, text/plain, text/markdown")
                                                val responseCode = conn.responseCode
                                                if (responseCode == 200) {
                                                    val content = conn.inputStream.bufferedReader().readText()
                                                    File(localDir, fileName).writeText(content)
                                                }
                                                conn.disconnect()
                                            } catch (_: Exception) { }
                                            downloaded++
                                            installProgress = 0.3f + 0.7f * downloaded.toFloat() / total.toFloat()
                                        }

                                        val entry = "${item.id}|${item.githubUrl}|${context.getString(item.nameResId)}"
                                        context.agiDataStore.edit { prefs ->
                                            val current = prefs[installedKey] ?: emptySet()
                                            prefs[installedKey] = current + entry
                                        }
                                    }
                                } catch (_: Exception) {
                                    withContext(Dispatchers.IO) { localDir.deleteRecursively() }
                                } finally {
                                    isInstalling = false
                                    installProgress = 0f
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AGIPrimary),
                        shape = RoundedCornerShape(8.dp),
                        enabled = !isInstalling
                    ) {
                        if (isInstalling) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = AGIText)
                        } else {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(14.dp))
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (isInstalling) "" else stringResource(R.string.install_btn), fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun ComingSoonCard(messageResId: Int) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = AGISurfaceVariant),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Filled.Star, contentDescription = null, tint = AGIWarning, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(messageResId), color = AGITextSecondary, fontSize = 13.sp)
        }
    }
}

@Composable
fun DeveloperCenterSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var devMode by remember { mutableStateOf(false) }
    var showPublishDialog by remember { mutableStateOf(false) }
    var publishName by remember { mutableStateOf("") }
    var publishDesc by remember { mutableStateOf("") }
    var publishCategory by remember { mutableStateOf("general") }
    var publishPricing by remember { mutableStateOf("free") }
    var publishPrice by remember { mutableStateOf("") }
    var publishTriggerKw by remember { mutableStateOf("") }
    var publishToolName by remember { mutableStateOf("") }
    var publishToolDesc by remember { mutableStateOf("") }
    var publishHandler by remember { mutableStateOf("") }
    var publishStatus by remember { mutableStateOf("") }

    val installedSkills = remember {
        val skillsDir = ai.frankenai.nativeapp.util.WorkspaceManager.getSkillsDir()
            ?: java.io.File(context.filesDir, "skills")
        ai.frankenai.nativeapp.agent.skills.SkillLoader(skillsDir).getAllSkillInfos()
    }
    var refreshTrigger by remember { mutableStateOf(0) }
    val refreshedInfos = remember(refreshTrigger) {
        val skillsDir = ai.frankenai.nativeapp.util.WorkspaceManager.getSkillsDir()
            ?: java.io.File(context.filesDir, "skills")
        ai.frankenai.nativeapp.agent.skills.SkillLoader(skillsDir).getAllSkillInfos()
    }

    SectionHeader(R.string.market_dev_center, R.string.market_dev_center_desc, Icons.Filled.AutoAwesome)

    Spacer(modifier = Modifier.height(12.dp))

    if (!devMode) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { devMode = true },
            colors = CardDefaults.cardColors(containerColor = AGIPrimary.copy(alpha = 0.06f)),
            shape = RoundedCornerShape(16.dp)
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(AGIPrimary.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = AGIPrimary, modifier = Modifier.size(24.dp))
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.market_dev_enable), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = AGIText)
                    Text(stringResource(R.string.market_dev_enable_desc), fontSize = 12.sp, color = AGITextSecondary)
                }
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = AGITextSecondary, modifier = Modifier.size(20.dp))
            }
        }
    } else {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = AGISurface),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = AGIPrimary, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.market_dev_center), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = AGIPrimary)
                }

                Spacer(modifier = Modifier.height(12.dp))

                Button(
                    onClick = { showPublishDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = AGIPrimary),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Filled.AddCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.market_dev_publish), color = Color.White, fontSize = 13.sp)
                }

                if (publishStatus.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (publishStatus.startsWith("�?)) AGISuccess.copy(alpha = 0.1f) else AGIWarning.copy(alpha = 0.1f)
                        ),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(publishStatus, modifier = Modifier.padding(8.dp), fontSize = 12.sp,
                            color = if (publishStatus.startsWith("�?)) AGISuccess else AGIWarning)
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(stringResource(R.string.market_dev_my_skills), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = AGIText)
                Spacer(modifier = Modifier.height(4.dp))
                Text("路径: ${ai.frankenai.nativeapp.util.WorkspaceManager.getSkillsDir()?.absolutePath ?: context.filesDir.resolve("skills").absolutePath}", fontSize = 10.sp, color = AGITextSecondary)
                Spacer(modifier = Modifier.height(8.dp))

                if (refreshedInfos.isEmpty()) {
                    Text(stringResource(R.string.market_dev_no_skills), fontSize = 12.sp, color = AGITextSecondary)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("将技能文件夹放入上述路径，每个技能需包含 skill.json �?SKILL.md", fontSize = 10.sp, color = AGITextSecondary)
                } else {
                    refreshedInfos.forEach { info ->
                        val compatLabel = when (info.compatibility) {
                            ai.frankenai.nativeapp.agent.skills.SkillCompatibility.FULL -> if (info.isInstructionOnly) "指令" else "工具"
                            ai.frankenai.nativeapp.agent.skills.SkillCompatibility.NEEDS_TERMUX -> "Termux"
                            ai.frankenai.nativeapp.agent.skills.SkillCompatibility.NEEDS_CLOUD_API -> "云端API"
                            ai.frankenai.nativeapp.agent.skills.SkillCompatibility.INCOMPATIBLE -> "不兼�?
                        }
                        val compatColor = when (info.compatibility) {
                            ai.frankenai.nativeapp.agent.skills.SkillCompatibility.FULL -> AGISuccess
                            ai.frankenai.nativeapp.agent.skills.SkillCompatibility.NEEDS_TERMUX -> AGIAccent
                            ai.frankenai.nativeapp.agent.skills.SkillCompatibility.NEEDS_CLOUD_API -> AGIWarning
                            ai.frankenai.nativeapp.agent.skills.SkillCompatibility.INCOMPATIBLE -> Color.Red
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (info.compatibility == ai.frankenai.nativeapp.agent.skills.SkillCompatibility.FULL) Icons.Filled.CheckCircle else Icons.Filled.Extension,
                                contentDescription = null,
                                tint = compatColor,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(info.manifest.name, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = AGIText)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(compatLabel, fontSize = 9.sp, color = compatColor,
                                        modifier = Modifier
                                            .background(compatColor.copy(alpha = 0.1f), RoundedCornerShape(4.dp))
                                            .padding(horizontal = 4.dp, vertical = 1.dp))
                                }
                                Text(
                                    info.manifest.description,
                                    fontSize = 11.sp,
                                    color = if (info.compatibility == ai.frankenai.nativeapp.agent.skills.SkillCompatibility.NEEDS_CLOUD_API) AGIWarning else AGITextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (info.compatibility != ai.frankenai.nativeapp.agent.skills.SkillCompatibility.INCOMPATIBLE) {
                                Spacer(modifier = Modifier.width(4.dp))
                                Switch(
                                    checked = info.isEnabled,
                                    onCheckedChange = { enable ->
                                        val enabledFile = java.io.File(info.dir, "enabled")
                                        if (enable) enabledFile.writeText("") else enabledFile.delete()
                                        refreshTrigger++
                                    },
                                    modifier = Modifier.height(24.dp),
                                    colors = SwitchDefaults.colors(checkedTrackColor = AGIPrimary)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showPublishDialog) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = AGISurface),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.AddCircle, contentDescription = null, tint = AGIPrimary, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.market_dev_publish_title), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = AGIPrimary)
                        Spacer(modifier = Modifier.weight(1f))
                        Icon(Icons.Filled.Close, contentDescription = null, tint = AGITextSecondary, modifier = Modifier.size(18.dp).clickable { showPublishDialog = false })
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(value = publishName, onValueChange = { publishName = it },
                        label = { Text(stringResource(R.string.market_dev_skill_name), fontSize = 12.sp) },
                        modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(12.dp))

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedTextField(value = publishDesc, onValueChange = { publishDesc = it },
                        label = { Text(stringResource(R.string.market_dev_skill_desc), fontSize = 12.sp) },
                        modifier = Modifier.fillMaxWidth(), maxLines = 3, shape = RoundedCornerShape(12.dp))

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = publishCategory, onValueChange = { publishCategory = it },
                            label = { Text(stringResource(R.string.market_dev_category), fontSize = 12.sp) },
                            modifier = Modifier.weight(1f), singleLine = true, shape = RoundedCornerShape(12.dp))

                        OutlinedTextField(value = publishTriggerKw, onValueChange = { publishTriggerKw = it },
                            label = { Text(stringResource(R.string.market_dev_trigger_kw), fontSize = 12.sp) },
                            placeholder = { Text(stringResource(R.string.market_dev_trigger_kw_placeholder), fontSize = 11.sp) },
                            modifier = Modifier.weight(1f), singleLine = true, shape = RoundedCornerShape(12.dp))
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(stringResource(R.string.market_dev_tool_def), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = AGIText)

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedTextField(value = publishToolName, onValueChange = { publishToolName = it },
                        label = { Text(stringResource(R.string.market_dev_tool_name), fontSize = 12.sp) },
                        modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(12.dp))

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedTextField(value = publishToolDesc, onValueChange = { publishToolDesc = it },
                        label = { Text(stringResource(R.string.market_dev_tool_desc), fontSize = 12.sp) },
                        modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(12.dp))

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedTextField(value = publishHandler, onValueChange = { publishHandler = it },
                        label = { Text(stringResource(R.string.market_dev_handler), fontSize = 12.sp) },
                        placeholder = { Text(stringResource(R.string.market_dev_handler_placeholder), fontSize = 11.sp) },
                        modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(12.dp))

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(stringResource(R.string.market_dev_pricing), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = AGIText)

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("free", "paid", "freemium").forEach { type ->
                            Button(
                                onClick = { publishPricing = type },
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (publishPricing == type) AGIPrimary else AGISurfaceVariant,
                                    contentColor = if (publishPricing == type) Color.White else AGIText
                                ),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Text(when(type) { "free" -> stringResource(R.string.pricing_free); "paid" -> stringResource(R.string.pricing_paid); else -> stringResource(R.string.pricing_freemium) }, fontSize = 12.sp)
                            }
                        }
                    }

                    if (publishPricing != "free") {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(value = publishPrice, onValueChange = { publishPrice = it },
                                label = { Text(stringResource(R.string.pricing_amount), fontSize = 12.sp) },
                                modifier = Modifier.weight(1f), singleLine = true, shape = RoundedCornerShape(12.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.market_cny), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = AGIText)
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                if (publishName.isNotBlank() && publishToolName.isNotBlank()) {
                                    publishStatus = "�?Published: $publishName"
                                    showPublishDialog = false
                                    publishName = ""
                                    publishDesc = ""
                                    publishToolName = ""
                                    publishToolDesc = ""
                                    publishHandler = ""
                                    publishPrice = ""
                                } else {
                                    publishStatus = "�?Name and tool name are required"
                                }
                            },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = AGIPrimary),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.market_dev_publish_btn), color = Color.White, fontSize = 13.sp)
                        }

                        OutlinedButton(
                            onClick = { showPublishDialog = false },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(stringResource(R.string.cancel), fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SkillPricingBadge(pricing: ai.frankenai.nativeapp.agent.SkillPricing) {
    val (label, color) = when (pricing.type) {
        "free" -> stringResource(R.string.pricing_free) to AGISuccess
        "paid" -> "¥${pricing.price}" to AGIWarning
        "freemium" -> stringResource(R.string.pricing_freemium) to AGIAccent
        else -> stringResource(R.string.pricing_free) to AGISuccess
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(color.copy(alpha = 0.15f))
            .padding(horizontal = 6.dp, vertical = 1.dp)
    ) {
        Text(label, fontSize = 10.sp, color = color, fontWeight = FontWeight.Bold)
    }
}
