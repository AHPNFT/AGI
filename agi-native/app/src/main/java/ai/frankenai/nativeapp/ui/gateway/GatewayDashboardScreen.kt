package ai.frankenai.nativeapp.ui.gateway

import androidx.compose.foundation.background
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
import androidx.compose.ui.unit.dp
import ai.frankenai.nativeapp.channel.plugins.ChannelPlugin
import ai.frankenai.nativeapp.channel.plugins.ChannelPluginRegistry
import ai.frankenai.nativeapp.plugin.PluginRegistry
import ai.frankenai.nativeapp.skills.Skill
import ai.frankenai.nativeapp.skills.FrankenAISkillManager
import ai.frankenai.nativeapp.hooks.HookManager

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GatewayDashboardScreen(
    onBack: () -> Unit
) {
    var selectedTab by remember { mutableStateOf(0) }
    val tabs = listOf("Overview", "Channels", "Plugins", "Skills", "Hooks", "Settings")

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Gateway Dashboard") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { /* TODO: Refresh */ }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            TabRow(selectedTabIndex = selectedTab) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = { Text(title) }
                    )
                }
            }

            when (selectedTab) {
                0 -> OverviewTab()
                1 -> ChannelsTab()
                2 -> PluginsTab()
                3 -> SkillsTab()
                4 -> HooksTab()
                5 -> SettingsTab()
            }
        }
    }
}

@Composable
fun OverviewTab() {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Gateway Status", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                    StatusRow("Server", "Running", Color.Green)
                    StatusRow("Port", "18789", Color.Unspecified)
                    StatusRow("Uptime", "2h 34m", Color.Unspecified)
                    StatusRow("Active Sessions", "12", Color.Unspecified)
                    StatusRow("Memory Usage", "245MB", Color.Unspecified)
                }
            }
        }

        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Quick Stats", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                    StatusRow("Messages Today", "1,234", Color.Unspecified)
                    StatusRow("Active Channels", "5", Color.Unspecified)
                    StatusRow("Enabled Plugins", "3", Color.Unspecified)
                    StatusRow("Loaded Skills", "8", Color.Unspecified)
                }
            }
        }
    }
}

@Composable
fun ChannelsTab() {
    val pluginRegistry = remember { ChannelPluginRegistry() }
    val channels = pluginRegistry.listPlugins()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        items(channels) { channel ->
            ChannelCard(channel)
        }
    }
}

@Composable
fun ChannelCard(channel: ChannelPlugin) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(channel.name, style = MaterialTheme.typography.titleMedium)
                Text(channel.description, style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = { /* TODO: Configure */ }) {
                Icon(Icons.Default.Settings, contentDescription = "Configure")
            }
        }
    }
}

@Composable
fun PluginsTab() {
    val pluginRegistry = remember { PluginRegistry() }
    val plugins = pluginRegistry.listPlugins()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        items(plugins) { plugin ->
            PluginCard(plugin)
        }
    }
}

@Composable
fun PluginCard(plugin: ai.frankenai.nativeapp.plugin.Plugin) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(plugin.name, style = MaterialTheme.typography.titleMedium)
                Text("v${plugin.version}", style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = { /* TODO: Toggle */ }) {
                Icon(Icons.Default.CheckCircle, contentDescription = "Status")
            }
        }
    }
}

@Composable
fun SkillsTab() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val skills = remember { mutableStateListOf<Skill>() }
    val skillManager = remember { FrankenAISkillManager(context) }

    LaunchedEffect(Unit) {
        val loaded = skillManager.listSkills()
        skills.addAll(loaded)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        items(skills) { skill ->
            SkillCard(skill)
        }
    }
}

@Composable
fun SkillCard(skill: Skill) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(skill.name, style = MaterialTheme.typography.titleMedium)
                Text(skill.description, style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = { /* TODO: Toggle */ }) {
                Icon(Icons.Default.Build, contentDescription = "Commands")
            }
        }
    }
}

@Composable
fun HooksTab() {
    val hookManager = remember { HookManager() }
    val hooks = hookManager.listHooks()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        items(hooks) { hook ->
            HookCard(hook)
        }
    }
}

@Composable
fun HookCard(hook: ai.frankenai.nativeapp.hooks.Hook) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(hook.id, style = MaterialTheme.typography.titleMedium)
                Text("Event: ${hook.event}", style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = { /* TODO: Toggle */ }) {
                Icon(Icons.Default.PlayArrow, contentDescription = "Execute")
            }
        }
    }
}

@Composable
fun SettingsTab() {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Gateway Settings", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                    SettingRow("Port", "18789")
                    SettingRow("Bind Mode", "Auto")
                    SettingRow("Auth Mode", "Token")
                    SettingRow("Max Sessions", "100")
                }
            }
        }

        item {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Advanced", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                    SettingRow("Cron Enabled", "Yes")
                    SettingRow("Max Cron Jobs", "50")
                    SettingRow("Session TTL", "24 hours")
                }
            }
        }
    }
}

@Composable
fun StatusRow(label: String, value: String, color: Color = Color.Unspecified) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

@Composable
fun SettingRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
