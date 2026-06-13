package ai.frankenai.desktop.ui.navigation

import ai.frankenai.desktop.agent.AgentOrchestrator
import ai.frankenai.desktop.ui.theme.AppColors
import ai.frankenai.desktop.util.RuntimeLogger
import ai.frankenai.desktop.util.SettingsManager
import ai.frankenai.desktop.util.Strings
import ai.frankenai.desktop.util.string
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ==================== ActivityBar (左侧图标栏) ====================
// 参考 VS Code: 52dp 宽，图标 + 文字标签，选中项有左侧指示条

@Composable
fun ActivityBar(
    currentScreen: Screen,
    onScreenSelected: (Screen) -> Unit,
    onToggleSidePanel: () -> Unit,
    isSidePanelVisible: Boolean
) {
    val items = listOf(Screen.Chat, Screen.Canvas, Screen.Talk, Screen.Settings)

    Column(
        modifier = Modifier
            .fillMaxHeight()
            .width(52.dp)
            .background(AppColors.ActivityBarBackground),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(6.dp))

        // Logo
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(AppColors.Primary),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Bolt,
                contentDescription = "AGI",
                tint = AppColors.OnPrimary,
                modifier = Modifier.size(22.dp)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 导航项 - 图标 + 文字
        items.forEach { screen ->
            val isSelected = screen == currentScreen
            ActivityBarItemV2(
                screen = screen,
                isSelected = isSelected,
                onClick = {
                    RuntimeLogger.logClick("ActivityBar", "screen=${screen.title}, action=${if (isSelected) "toggle_panel" else "switch_screen"}")
                    if (isSelected) {
                        onToggleSidePanel()
                    } else {
                        onScreenSelected(screen)
                    }
                }
            )
            Spacer(modifier = Modifier.height(4.dp))
        }

        Spacer(modifier = Modifier.weight(1f))

        // 底部: 切换 SidePanel 按钮
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clickable(onClick = {
                    RuntimeLogger.logClick("ActivityBar", "action=toggle_panel, current=${if (isSidePanelVisible) "visible" else "hidden"}")
                    onToggleSidePanel()
                }),
            contentAlignment = Alignment.Center
        ) {
            val iconColor = if (isSidePanelVisible) AppColors.ActivityBarActiveForeground else AppColors.ActivityBarForeground
            Icon(
                Icons.Filled.ViewSidebar,
                contentDescription = "Toggle Panel",
                tint = iconColor,
                modifier = Modifier.size(20.dp)
            )
        }

        Spacer(modifier = Modifier.height(4.dp))
    }
}

@Composable
private fun ActivityBarItemV2(
    screen: Screen,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val indicatorAlpha by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = tween(200),
        label = "indicator"
    )

    val iconColor by animateColorAsState(
        targetValue = if (isSelected) AppColors.ActivityBarActiveForeground else AppColors.ActivityBarForeground,
        animationSpec = tween(200),
        label = "iconColor"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // 左侧选中指示条
        if (indicatorAlpha > 0f) {
            Box(
                modifier = Modifier
                    .align(Alignment.Start)
                    .offset(x = 0.dp)
                    .width(2.dp)
                    .height(20.dp)
                    .background(AppColors.ActivityBarIndicator.copy(alpha = indicatorAlpha))
            )
        }

        Icon(
            imageVector = if (isSelected) screen.selectedIcon else screen.unselectedIcon,
            contentDescription = screen.title,
            tint = iconColor,
            modifier = Modifier.size(20.dp)
        )

        Spacer(modifier = Modifier.height(2.dp))

        // 小文字标签
        Text(
            text = when (screen) {
                Screen.Chat -> string("nav_chat_short")
                Screen.Canvas -> string("nav_canvas_short")
                Screen.Talk -> string("nav_talk_short")
                Screen.Settings -> string("nav_settings_short")
            },
            fontSize = 9.sp,
            color = iconColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// ==================== SidePanel (侧边面板) ====================
// 参考 VS Code: 200dp 宽，更紧凑，标题 + 列表

@Composable
fun SidePanel(
    currentScreen: Screen,
    orchestrator: AgentOrchestrator
) {
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .width(200.dp)
            .background(AppColors.SidePanelBackground)
            .border(width = 1.dp, color = AppColors.SidePanelBorder)
    ) {
        // 标题栏
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = currentScreen.title,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppColors.OnSurface,
                letterSpacing = 0.3.sp
            )
        }

        HorizontalDivider(color = AppColors.SidePanelBorder, thickness = 1.dp)

        when (currentScreen) {
            Screen.Chat -> ChatSidePanel(orchestrator)
            Screen.Canvas -> CanvasSidePanel()
            Screen.Talk -> TalkSidePanel()
            Screen.Settings -> SettingsSidePanel()
        }
    }
}

@Composable
private fun ChatSidePanel(orchestrator: AgentOrchestrator) {
    var sessions by remember { mutableStateOf(listOf("Session 1", "Session 2", "Session 3")) }
    var searchText by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize()) {
        // 搜索框
        OutlinedTextField(
            value = searchText,
            onValueChange = { searchText = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            placeholder = {
                Text(string("search"), fontSize = 11.sp, color = AppColors.OutlineVariant)
            },
            leadingIcon = {
                Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(14.dp), tint = AppColors.OutlineVariant)
            },
            shape = RoundedCornerShape(6.dp),
            singleLine = true,
            textStyle = LocalTextStyle.current.copy(fontSize = 11.sp, color = AppColors.OnSurface),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = AppColors.SurfaceVariant,
                unfocusedContainerColor = AppColors.SurfaceVariant,
                focusedBorderColor = AppColors.Primary.copy(alpha = 0.5f),
                unfocusedBorderColor = Color.Transparent,
                cursorColor = AppColors.Primary
            )
        )

        // 会话列表标题
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                string("conversations").uppercase(),
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                color = AppColors.OutlineVariant,
                letterSpacing = 0.8.sp
            )
            IconButton(
                onClick = {
                    RuntimeLogger.logClick("SidePanel", "action=new_session")
                    orchestrator.newSession()
                    sessions = sessions + "Session ${sessions.size + 1}"
                },
                modifier = Modifier.size(22.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = "New", modifier = Modifier.size(12.dp), tint = AppColors.OnSurfaceVariant)
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            items(sessions) { session ->
                SidePanelItem(
                    title = session,
                    icon = Icons.Default.ChatBubbleOutline,
                    isSelected = session == sessions.last(),
                    onClick = {
                        RuntimeLogger.logClick("SidePanel", "action=select_session, session=$session")
                    }
                )
            }
        }
    }
}

@Composable
private fun CanvasSidePanel() {
    Column(modifier = Modifier.fillMaxSize().padding(8.dp)) {
        Text(
            string("layers").uppercase(),
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            color = AppColors.OutlineVariant,
            letterSpacing = 0.8.sp
        )
        Spacer(modifier = Modifier.height(6.dp))
        SidePanelItem(title = string("layer_background"), icon = Icons.Default.Layers, isSelected = true, onClick = {})
        SidePanelItem(title = string("layer_drawing"), icon = Icons.Default.Draw, isSelected = false, onClick = {})
    }
}

@Composable
private fun TalkSidePanel() {
    Column(modifier = Modifier.fillMaxSize().padding(8.dp)) {
        Text(
            string("voice_settings").uppercase(),
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            color = AppColors.OutlineVariant,
            letterSpacing = 0.8.sp
        )
        Spacer(modifier = Modifier.height(6.dp))
        SidePanelItem(title = string("microphone"), icon = Icons.Default.Mic, isSelected = false, onClick = {})
        SidePanelItem(title = string("speaker"), icon = Icons.AutoMirrored.Filled.VolumeUp, isSelected = false, onClick = {})
    }
}

@Composable
private fun SettingsSidePanel() {
    val sections = listOf(
        string("model_tab") to Icons.Default.Cloud,
        string("local_model_tab") to Icons.Default.Psychology,
        string("voice_tab") to Icons.Default.Mic,
        string("tools_tab") to Icons.Default.Build,
        string("skills_tab") to Icons.Default.Extension,
        string("channels_tab") to Icons.Default.Hub,
        string("gateway_tab") to Icons.Default.Language,
        string("security_tab") to Icons.Default.Security,
        string("workspace_tab") to Icons.Default.Folder,
        string("logs_tab") to Icons.Default.Terminal,
        string("about_tab") to Icons.Default.Info
    )

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        items(sections) { (title, icon) ->
            SidePanelItem(
                title = title,
                icon = icon,
                isSelected = title == string("model_tab"),
                onClick = {}
            )
        }
    }
}

@Composable
private fun SidePanelItem(
    title: String,
    icon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()

    val bgColor by animateColorAsState(
        targetValue = when {
            isSelected -> AppColors.Primary.copy(alpha = 0.12f)
            isHovered -> AppColors.Primary.copy(alpha = 0.05f)
            else -> Color.Transparent
        },
        animationSpec = tween(150),
        label = "bgColor"
    )

    val textColor by animateColorAsState(
        targetValue = if (isSelected) AppColors.PrimaryLight else AppColors.OnSurfaceVariant,
        animationSpec = tween(150),
        label = "textColor"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraSmall)
            .background(bgColor)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = textColor
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            title,
            fontSize = 11.sp,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// ==================== TabBar (标签栏) ====================
// 参考 VS Code: 更紧凑，图标 + 文字，关闭按钮

@Composable
fun TabBar(
    tabs: List<Screen>,
    currentScreen: Screen,
    onTabSelected: (Screen) -> Unit,
    onTabClosed: (Screen) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(32.dp)
            .background(AppColors.TabBarBackground)
            .border(width = 1.dp, color = AppColors.TabBorder)
    ) {
        tabs.forEach { screen ->
            val isActive = screen == currentScreen
            TabItem(
                screen = screen,
                isActive = isActive,
                onSelect = {
                    RuntimeLogger.logClick("TabBar", "action=select_tab, screen=${screen.title}")
                    onTabSelected(screen)
                },
                onClose = {
                    RuntimeLogger.logClick("TabBar", "action=close_tab, screen=${screen.title}")
                    onTabClosed(screen)
                },
                canClose = tabs.size > 1
            )
        }
    }
}

@Composable
private fun TabItem(
    screen: Screen,
    isActive: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit,
    canClose: Boolean
) {
    val interactionSource = remember { MutableInteractionSource() }

    val bgColor by animateColorAsState(
        targetValue = if (isActive) AppColors.TabActiveBackground else AppColors.TabInactiveBackground,
        animationSpec = tween(150),
        label = "tabBg"
    )

    val textColor by animateColorAsState(
        targetValue = if (isActive) AppColors.TabActiveForeground else AppColors.TabInactiveForeground,
        animationSpec = tween(150),
        label = "tabText"
    )

    Row(
        modifier = Modifier
            .height(32.dp)
            .background(bgColor)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onSelect)
            .padding(horizontal = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isActive) {
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .height(14.dp)
                    .background(AppColors.ActivityBarIndicator)
            )
            Spacer(modifier = Modifier.width(4.dp))
        } else {
            Spacer(modifier = Modifier.width(6.dp))
        }

        Icon(
            imageVector = if (isActive) screen.selectedIcon else screen.unselectedIcon,
            contentDescription = null,
            modifier = Modifier.size(12.dp),
            tint = textColor
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            screen.title,
            fontSize = 11.sp,
            color = textColor,
            maxLines = 1
        )

        if (canClose) {
            Spacer(modifier = Modifier.width(2.dp))
            IconButton(
                onClick = onClose,
                modifier = Modifier.size(14.dp)
            ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = "Close",
                    modifier = Modifier.size(8.dp),
                    tint = AppColors.TabInactiveForeground
                )
            }
        }

        Spacer(modifier = Modifier.width(2.dp))
    }
}

// ==================== StatusBar (状态栏) ====================
// 底部状态栏，显示模型、工具数、语言、版本

@Composable
fun StatusBar(
    orchestrator: AgentOrchestrator,
    currentScreen: Screen
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(20.dp)
            .background(AppColors.StatusBarBackground)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StatusBarItem(
            icon = Icons.Default.Cloud,
            text = SettingsManager.cloudModel.ifEmpty { string("no_model") },
            prominent = SettingsManager.cloudEnabled
        )

        StatusBarItem(
            icon = Icons.Default.Build,
            text = "${orchestrator.getToolCount()} ${string("tools_lower")}"
        )

        Spacer(modifier = Modifier.weight(1f))

        StatusBarItem(
            icon = Icons.Default.Language,
            text = Strings.currentLanguage.uppercase()
        )

        StatusBarItem(
            icon = null,
            text = "v1.8.7",
            prominent = true
        )
    }
}

@Composable
private fun StatusBarItem(
    icon: ImageVector?,
    text: String,
    prominent: Boolean = false
) {
    Row(
        modifier = Modifier
            .height(20.dp)
            .then(
                if (prominent) Modifier.background(AppColors.StatusBarProminentBackground).padding(horizontal = 6.dp)
                else Modifier.padding(horizontal = 4.dp)
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(10.dp),
                tint = if (prominent) AppColors.StatusBarProminentForeground else AppColors.StatusBarForeground
            )
            Spacer(modifier = Modifier.width(3.dp))
        }
        Text(
            text,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace,
            color = if (prominent) AppColors.StatusBarProminentForeground else AppColors.StatusBarForeground
        )
    }
}
