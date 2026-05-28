package ai.frankenai.nativeapp.ui

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Store
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.WindowInsets
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import ai.frankenai.nativeapp.R
import ai.frankenai.nativeapp.ui.screen.CanvasScreen
import ai.frankenai.nativeapp.ui.screen.ChannelGatewayScreen
import ai.frankenai.nativeapp.ui.screen.ChatScreen
import ai.frankenai.nativeapp.ui.screen.CloudModelConfigScreen
import ai.frankenai.nativeapp.ui.screen.LogViewerScreen
import ai.frankenai.nativeapp.ui.screen.MarketScreen
import ai.frankenai.nativeapp.ui.screen.PermissionGuideScreen
import ai.frankenai.nativeapp.ui.screen.SettingsAdvancedScreen
import ai.frankenai.nativeapp.ui.screen.SettingsAboutScreen
import ai.frankenai.nativeapp.ui.screen.SettingsGeneralScreen
import ai.frankenai.nativeapp.ui.screen.SettingsModelScreen
import ai.frankenai.nativeapp.ui.screen.SettingsPermissionsScreen
import ai.frankenai.nativeapp.ui.screen.ConfigManagerScreen
import ai.frankenai.nativeapp.ui.screen.McpServerScreen
import ai.frankenai.nativeapp.ui.screen.SettingsScreen
import ai.frankenai.nativeapp.ui.screen.SettingsThemeScreen
import ai.frankenai.nativeapp.ui.screen.SettingsVoiceScreen
import ai.frankenai.nativeapp.ui.screen.SettingsWakeWordScreen
import ai.frankenai.nativeapp.ui.screen.TalkModeScreen
import ai.frankenai.nativeapp.ui.screen.TokenStatsScreen

sealed class Screen(val route: String, val labelResId: Int, val icon: ImageVector) {
    data object Chat : Screen("chat", R.string.chat, Icons.Filled.Chat)
    data object Market : Screen("market", R.string.market, Icons.Filled.Store)
    data object Settings : Screen("settings", R.string.settings, Icons.Filled.Settings)
}

sealed class SettingsRoute(val route: String) {
    data object Model : SettingsRoute("settings/model")
    data object CloudConfig : SettingsRoute("settings/cloud_config")
    data object Permissions : SettingsRoute("settings/permissions")
    data object Advanced : SettingsRoute("settings/advanced")
    data object General : SettingsRoute("settings/general")
    data object Theme : SettingsRoute("settings/theme")
    data object About : SettingsRoute("settings/about")
    data object Voice : SettingsRoute("settings/voice")
    data object PermissionGuide : SettingsRoute("settings/permission_guide")
    data object LogViewer : SettingsRoute("settings/log")
    data object ChannelGateway : SettingsRoute("settings/channel_gateway")
    data object TokenStats : SettingsRoute("settings/token_stats")
    data object WakeWord : SettingsRoute("settings/wake_word")
    data object Canvas : SettingsRoute("settings/canvas")
    data object TalkMode : SettingsRoute("settings/talk_mode")
    data object McpServer : SettingsRoute("settings/mcp_server")
    data object ConfigManager : SettingsRoute("settings/config_manager")
}

@Composable
fun AGIApp() {
    val navController = rememberNavController()
    val screens = listOf(Screen.Chat, Screen.Market, Screen.Settings)
    val context = LocalContext.current
    var startDestination by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val hasOverlayPermission = Settings.canDrawOverlays(context)
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val isIgnoringBattery = pm.isIgnoringBatteryOptimizations(context.packageName)
        val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: ""
        val isNotificationListenerEnabled = flat.contains(context.packageName)
        val hasFileAccessPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }

        val allGranted = hasOverlayPermission && isIgnoringBattery && isNotificationListenerEnabled && hasFileAccessPermission
        startDestination = if (allGranted) Screen.Chat.route else SettingsRoute.Permissions.route
    }

    if (startDestination == null) return

    LaunchedEffect(Unit) {
        NavigationCommand.command.collect { cmd ->
            if (cmd != null) {
                val targetRoute = when (cmd.route) {
                    "chat" -> Screen.Chat.route
                    "settings" -> Screen.Settings.route
                    else -> null
                }
                if (targetRoute != null) {
                    navController.navigate(targetRoute) {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
                if (cmd.voiceInput == null) {
                    NavigationCommand.consume()
                }
            }
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showBottomBar = currentRoute in listOf(Screen.Market.route, Screen.Settings.route)

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    modifier = Modifier.height(48.dp),
                    containerColor = Color.Transparent
                ) {
                    val currentDestination = navBackStackEntry?.destination
                    screens.forEach { screen ->
                        NavigationBarItem(
                            icon = {
                                Icon(
                                    screen.icon,
                                    contentDescription = stringResource(screen.labelResId),
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            label = {
                                Text(
                                    stringResource(screen.labelResId),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            },
                            selected = currentDestination?.hierarchy?.any { it.route == screen.route } == true,
                            onClick = {
                                navController.navigate(screen.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = Color.Transparent
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = startDestination!!,
            modifier = Modifier.padding(innerPadding),
            enterTransition = { slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(300)) },
            exitTransition = { slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(300)) },
            popEnterTransition = { slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(300)) },
            popExitTransition = { slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(300)) }
        ) {
            composable(Screen.Chat.route) {
                ChatScreen(
                    navController = navController,
                    onNavigateToSettings = { navController.navigate(Screen.Settings.route) },
                    onNavigateToModel = { navController.navigate(SettingsRoute.Model.route) }
                )
            }
            composable(Screen.Market.route) {
                MarketScreen()
            }
            composable(Screen.Settings.route) {
                SettingsScreen(
                    onNavigateToModel = { navController.navigate(SettingsRoute.Model.route) },
                    onNavigateToCloudConfig = { navController.navigate(SettingsRoute.CloudConfig.route) },
                    onNavigateToPermissions = { navController.navigate(SettingsRoute.Permissions.route) },
                    onNavigateToGeneral = { navController.navigate(SettingsRoute.General.route) },
                    onNavigateToTheme = { navController.navigate(SettingsRoute.Theme.route) },
                    onNavigateToAbout = { navController.navigate(SettingsRoute.About.route) },
                    onNavigateToVoice = { navController.navigate(SettingsRoute.Voice.route) },
                    onNavigateToPermissionGuide = { navController.navigate(SettingsRoute.PermissionGuide.route) },
                    onNavigateToChannelGateway = { navController.navigate(SettingsRoute.ChannelGateway.route) },
                    onNavigateToTokenStats = { navController.navigate(SettingsRoute.TokenStats.route) },
                    onNavigateToWakeWord = { navController.navigate(SettingsRoute.WakeWord.route) },
                    onNavigateToMcpServer = { navController.navigate(SettingsRoute.McpServer.route) },
                    onNavigateToConfigManager = { navController.navigate(SettingsRoute.ConfigManager.route) }
                )
            }
            composable(SettingsRoute.Model.route) {
                SettingsModelScreen(onBack = { navController.popBackStack() })
            }
            composable(SettingsRoute.Permissions.route) {
                SettingsPermissionsScreen(
                    onBack = { navController.popBackStack() },
                    onNavigateToPermissionGuide = { navController.navigate(SettingsRoute.PermissionGuide.route) },
                    onNavigateToAdvanced = { navController.navigate(SettingsRoute.Advanced.route) },
                    onEnterAGI = { navController.navigate(Screen.Chat.route) }
                )
            }
            composable(SettingsRoute.Advanced.route) {
                SettingsAdvancedScreen(onBack = { navController.popBackStack() })
            }
            composable(SettingsRoute.General.route) {
                SettingsGeneralScreen(onBack = { navController.popBackStack() })
            }
            composable(SettingsRoute.Theme.route) {
                SettingsThemeScreen(onBack = { navController.popBackStack() })
            }
            composable(SettingsRoute.About.route) {
                SettingsAboutScreen(
                    onBack = { navController.popBackStack() },
                    onNavigateToLogViewer = { navController.navigate(SettingsRoute.LogViewer.route) }
                )
            }
            composable(SettingsRoute.Voice.route) {
                SettingsVoiceScreen(onBack = { navController.popBackStack() })
            }
            composable(SettingsRoute.PermissionGuide.route) {
                PermissionGuideScreen(onBack = { navController.popBackStack() })
            }
            composable(SettingsRoute.LogViewer.route) {
                LogViewerScreen(onBack = { navController.popBackStack() })
            }
            composable(SettingsRoute.ChannelGateway.route) {
                ChannelGatewayScreen(onBack = { navController.popBackStack() })
            }
            composable(SettingsRoute.CloudConfig.route) {
                CloudModelConfigScreen(onBack = { navController.popBackStack() })
            }
            composable(SettingsRoute.TokenStats.route) {
                TokenStatsScreen(onNavigateBack = { navController.popBackStack() })
            }
            composable(SettingsRoute.Canvas.route) {
                CanvasScreen(onBack = { navController.popBackStack() })
            }
            composable(SettingsRoute.TalkMode.route) {
                TalkModeScreen(onBack = { navController.popBackStack() })
            }
            composable(SettingsRoute.WakeWord.route) {
                SettingsWakeWordScreen(onBack = { navController.popBackStack() })
            }
            composable(SettingsRoute.McpServer.route) {
                McpServerScreen(onBack = { navController.popBackStack() })
            }
            composable(SettingsRoute.ConfigManager.route) {
                ConfigManagerScreen(onBack = { navController.popBackStack() })
            }
        }
    }
}
