package ai.frankenai.nativeapp.ui.screen

import ai.frankenai.nativeapp.R
import ai.frankenai.nativeapp.agiDataStore
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.widget.Toast
import android.provider.Settings
import android.text.TextUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Help
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import ai.frankenai.nativeapp.agent.accessibility.FrankenAIAccessibilityService
import ai.frankenai.nativeapp.agent.permissions.RootCheckResult
import ai.frankenai.nativeapp.agent.permissions.RootManager
import ai.frankenai.nativeapp.ui.theme.AGIPrimary
import ai.frankenai.nativeapp.ui.theme.AGISuccess
import ai.frankenai.nativeapp.ui.theme.AGISurface
import ai.frankenai.nativeapp.ui.theme.AGIText
import ai.frankenai.nativeapp.ui.theme.AGITextSecondary
import ai.frankenai.nativeapp.ui.theme.AGIWarning
import ai.frankenai.nativeapp.util.RuntimeLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionGuideScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var refreshKey by remember { mutableIntStateOf(0) }
    var isAutoGranting by remember { mutableIntStateOf(0) }
    val autoGrantScope = remember { CoroutineScope(Dispatchers.IO + SupervisorJob()) }

    var adbPathValue by remember { mutableStateOf("") }
    var adbDeviceValue by remember { mutableStateOf("") }
    var showAdbTutorial by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val prefs = context.agiDataStore.data.first()
        adbPathValue = prefs[stringPreferencesKey("adb_binary_path")] ?: ""
        adbDeviceValue = prefs[stringPreferencesKey("adb_device_address")] ?: ""
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshKey++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isAccessibilityEnabled = remember(refreshKey) { isAccessibilityServiceEnabled(context) }
    val hasOverlayPermission = remember(refreshKey) { Settings.canDrawOverlays(context) }
    val isIgnoringBattery = remember(refreshKey) {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        pm.isIgnoringBatteryOptimizations(context.packageName)
    }
    val hasNotificationPermission = remember(refreshKey) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) true
        else context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
    }
    val hasAppListPermission = remember(refreshKey) {
        try {
            context.packageManager.getInstalledApplications(0).size > 0
        } catch (_: Exception) { false }
    }
    val hasCameraPermission = remember(refreshKey) { checkPerm(context, android.Manifest.permission.CAMERA) }
    val hasMicrophonePermission = remember(refreshKey) { checkPerm(context, android.Manifest.permission.RECORD_AUDIO) }
    val hasLocationPermission = remember(refreshKey) { checkPerm(context, android.Manifest.permission.ACCESS_FINE_LOCATION) }
    val hasContactsPermission = remember(refreshKey) { checkPerm(context, android.Manifest.permission.READ_CONTACTS) }
    val hasPhonePermission = remember(refreshKey) { checkPerm(context, android.Manifest.permission.CALL_PHONE) }
    val hasSmsPermission = remember(refreshKey) { checkPerm(context, android.Manifest.permission.SEND_SMS) }
    val hasStoragePermission = remember(refreshKey) { checkStoragePerm(context) }
    val isDeviceRooted = remember(refreshKey) { RootManager.isDeviceRooted() }
    var rootGranted by remember { mutableIntStateOf(0) }
    val hasRootAccess = remember(rootGranted) {
        if (!isDeviceRooted) false
        else RootManager.requestRootAccess() is RootCheckResult.Granted
    }

    val systemGranted = listOf(isAccessibilityEnabled, hasOverlayPermission, isIgnoringBattery, hasNotificationPermission, hasAppListPermission, hasRootAccess).count { it }
    val runtimeGranted = listOf(hasCameraPermission, hasMicrophonePermission, hasLocationPermission, hasContactsPermission, hasPhonePermission, hasSmsPermission, hasStoragePermission).count { it }
    val totalGranted = systemGranted + runtimeGranted
    val totalPermissions = 14
    val progress = totalGranted.toFloat() / totalPermissions

    val runtimePermissions = buildList {
        add(android.Manifest.permission.CAMERA)
        add(android.Manifest.permission.RECORD_AUDIO)
        add(android.Manifest.permission.ACCESS_FINE_LOCATION)
        add(android.Manifest.permission.READ_CONTACTS)
        add(android.Manifest.permission.CALL_PHONE)
        add(android.Manifest.permission.SEND_SMS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(android.Manifest.permission.READ_MEDIA_IMAGES)
            add(android.Manifest.permission.READ_MEDIA_AUDIO)
            add(android.Manifest.permission.READ_MEDIA_VIDEO)
        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            add(android.Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }.toTypedArray()

    val multiplePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        refreshKey++
    }

    val storageSettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { _ ->
        refreshKey++
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        TopAppBar(
            title = { Text(stringResource(R.string.permission_guide_title), color = AGIText) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.back), tint = AGIText)
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = AGIPrimary.copy(alpha = 0.08f)),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.permission_progress, totalGranted, totalPermissions),
                            fontWeight = FontWeight.Bold,
                            color = AGIPrimary,
                            fontSize = 16.sp
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            "${(progress * 100).toInt()}%",
                            fontWeight = FontWeight.Bold,
                            color = AGIPrimary,
                            fontSize = 16.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp),
                        color = if (progress >= 1f) AGISuccess else AGIPrimary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.permission_guide_desc),
                        color = AGITextSecondary,
                        fontSize = 13.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                stringResource(R.string.onboarding_system_permissions),
                fontWeight = FontWeight.Bold,
                color = AGIText,
                fontSize = 16.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                stringResource(R.string.onboarding_system_permissions_desc),
                color = AGITextSecondary,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(12.dp))

            PermCard(
                icon = Icons.Filled.TouchApp,
                title = stringResource(R.string.accessibility_service),
                desc = stringResource(R.string.onboarding_accessibility_desc),
                granted = isAccessibilityEnabled,
                onClick = {
                    RuntimeLogger.d("PermissionGuide", "[权限引导] 点击无障碍权�?)
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
            PermCard(
                icon = Icons.Filled.Memory,
                title = stringResource(R.string.overlay_permission),
                desc = stringResource(R.string.onboarding_overlay_desc),
                granted = hasOverlayPermission,
                onClick = {
                    RuntimeLogger.d("PermissionGuide", "[权限引导] 点击悬浮窗权�?)
                    context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
                        data = Uri.parse("package:${context.packageName}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
            PermCard(
                icon = Icons.Filled.BatteryAlert,
                title = stringResource(R.string.battery_optimization),
                desc = stringResource(R.string.onboarding_battery_desc),
                granted = isIgnoringBattery,
                onClick = {
                    RuntimeLogger.d("PermissionGuide", "[权限引导] 点击电池优化")
                    try {
                        context.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                            data = Uri.parse("package:${context.packageName}")
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        })
                    } catch (_: Exception) {
                        context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        })
                    }
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
            PermCard(
                icon = Icons.Filled.Notifications,
                title = stringResource(R.string.notification_permission),
                desc = stringResource(R.string.onboarding_notification_desc),
                granted = hasNotificationPermission,
                onClick = {
                    RuntimeLogger.d("PermissionGuide", "[权限引导] 点击通知权限")
                    context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
            PermCard(
                icon = Icons.Filled.PhoneAndroid,
                title = stringResource(R.string.app_list_permission),
                desc = stringResource(R.string.onboarding_app_list_desc),
                granted = hasAppListPermission,
                onClick = {
                    RuntimeLogger.d("PermissionGuide", "[权限引导] 点击应用列表权限")
                    try {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.parse("package:${context.packageName}")
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        })
                    } catch (_: Exception) {}
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
            PermCard(
                icon = Icons.Filled.Warning,
                title = stringResource(R.string.onboarding_autostart_title),
                desc = stringResource(R.string.onboarding_autostart_desc),
                granted = false,
                onClick = {
                    RuntimeLogger.d("PermissionGuide", "[权限引导] 点击自启动设�?)
                    tryAutoStartSettings(context)
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
            PermCard(
                icon = Icons.Filled.Security,
                title = stringResource(R.string.root_permission_title),
                desc = if (hasRootAccess) stringResource(R.string.root_already_granted)
                       else if (isDeviceRooted) stringResource(R.string.root_available_not_granted_desc)
                       else stringResource(R.string.root_not_available_desc),
                granted = hasRootAccess,
                showAction = isDeviceRooted && !hasRootAccess,
                onClick = {
                    RuntimeLogger.d("PermissionGuide", "[权限引导] 点击Root权限")
                    if (isDeviceRooted && !hasRootAccess) {
                        rootGranted++
                    }
                }
            )

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                "ADB 无线调试配置",
                fontWeight = FontWeight.Bold,
                color = AGIText,
                fontSize = 16.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "通过 ADB 无线调试，frankenAI 可以远程控制设备。需要填�?ADB 路径和设备地址两个数值�?,
                color = AGITextSecondary,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(12.dp))

            Card(
                modifier = Modifier.fillMaxWidth().clickable { showAdbTutorial = true },
                colors = CardDefaults.cardColors(containerColor = AGIPrimary.copy(alpha = 0.08f)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Help, contentDescription = null, tint = AGIPrimary, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.adb_tutorial_button), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = AGIPrimary)
                        Text(stringResource(R.string.adb_tutorial_button_desc), fontSize = 12.sp, color = AGITextSecondary)
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = AGISurface),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.adb_path_title), color = AGIText, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = adbPathValue,
                        onValueChange = { adbPathValue = it },
                        label = { Text(stringResource(R.string.adb_path_hint_text), color = AGITextSecondary, fontSize = 12.sp) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AGIPrimary, unfocusedBorderColor = MaterialTheme.colorScheme.surfaceVariant, focusedTextColor = AGIText, unfocusedTextColor = AGIText, cursorColor = AGIPrimary),
                        singleLine = true
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = AGISurface),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.adb_device_title), color = AGIText, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = adbDeviceValue,
                        onValueChange = { adbDeviceValue = it },
                        label = { Text(stringResource(R.string.adb_device_hint_text), color = AGITextSecondary, fontSize = 12.sp) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AGIPrimary, unfocusedBorderColor = MaterialTheme.colorScheme.surfaceVariant, focusedTextColor = AGIText, unfocusedTextColor = AGIText, cursorColor = AGIPrimary),
                        singleLine = true
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = {
                    scope.launch {
                        context.agiDataStore.edit {
                            it[stringPreferencesKey("adb_binary_path")] = adbPathValue
                            it[stringPreferencesKey("adb_device_address")] = adbDeviceValue
                        }
                    }
                    Toast.makeText(context, "ADB配置已保�?, Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AGIPrimary)
            ) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("保存ADB配置")
            }

            Spacer(modifier = Modifier.height(24.dp))

            val allSystemAutoGranted = hasOverlayPermission && isIgnoringBattery && hasAppListPermission
            if (isAccessibilityEnabled && !allSystemAutoGranted) {
                Button(
                    onClick = {
                        RuntimeLogger.i("PermissionGuide", "[权限引导] 开始一键自动授权系统权�?)
                        isAutoGranting++
                        autoGrantScope.launch {
                            val service = FrankenAIAccessibilityService.instance
                            if (service == null) {
                                RuntimeLogger.e("PermissionGuide", "[权限引导] 无障碍服务未启用，无法自动授�?)
                                return@launch
                            }
                            if (!hasOverlayPermission) {
                                RuntimeLogger.i("PermissionGuide", "[权限引导] 自动授予悬浮窗权�?)
                                ai.frankenai.nativeapp.agent.permissions.PermissionManager.autoGrantPermission(context, ai.frankenai.nativeapp.agent.permissions.PermissionType.OVERLAY)
                                delay(1000)
                                refreshKey++
                            }
                            if (!isIgnoringBattery) {
                                RuntimeLogger.i("PermissionGuide", "[权限引导] 自动授予电池优化豁免")
                                ai.frankenai.nativeapp.agent.permissions.PermissionManager.autoGrantPermission(context, ai.frankenai.nativeapp.agent.permissions.PermissionType.BATTERY_OPTIMIZATION)
                                delay(1000)
                                refreshKey++
                            }
                            if (!hasAppListPermission) {
                                RuntimeLogger.i("PermissionGuide", "[权限引导] 自动授予应用列表权限")
                                ai.frankenai.nativeapp.agent.permissions.PermissionManager.autoGrantPermission(context, ai.frankenai.nativeapp.agent.permissions.PermissionType.APP_LIST)
                                delay(1000)
                                refreshKey++
                            }
                            RuntimeLogger.i("PermissionGuide", "[权限引导] 一键自动授权完�?)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = AGIPrimary, contentColor = Color.White),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Filled.TouchApp, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.auto_grant_permissions), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                stringResource(R.string.onboarding_runtime_permissions),
                fontWeight = FontWeight.Bold,
                color = AGIText,
                fontSize = 16.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                stringResource(R.string.onboarding_runtime_permissions_desc),
                color = AGITextSecondary,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(12.dp))

            val allRuntimeGranted = hasCameraPermission && hasMicrophonePermission &&
                    hasLocationPermission && hasContactsPermission &&
                    hasPhonePermission && hasSmsPermission && hasStoragePermission

            if (allRuntimeGranted) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = AGISuccess.copy(alpha = 0.1f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = AGISuccess, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            stringResource(R.string.all_runtime_granted),
                            color = AGISuccess,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }
                }
            } else {
                Button(
                    onClick = {
                        RuntimeLogger.i("PermissionGuide", "[权限引导] 用户点击一键授予运行时权限")
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !android.os.Environment.isExternalStorageManager()) {
                            try {
                                val intent = Intent(
                                    android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                    android.net.Uri.parse("package:${context.packageName}")
                                )
                                storageSettingsLauncher.launch(intent)
                            } catch (_: Exception) {
                                val intent = Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                                storageSettingsLauncher.launch(intent)
                            }
                        }
                        multiplePermissionLauncher.launch(runtimePermissions)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = AGIPrimary, contentColor = Color.White),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.grant_all_runtime), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            RuntimePermItem(Icons.Filled.CameraAlt, stringResource(R.string.permission_camera), stringResource(R.string.permission_camera_desc), hasCameraPermission)
            Spacer(modifier = Modifier.height(6.dp))
            RuntimePermItem(Icons.Filled.Mic, stringResource(R.string.permission_microphone), stringResource(R.string.permission_microphone_desc), hasMicrophonePermission)
            Spacer(modifier = Modifier.height(6.dp))
            RuntimePermItem(Icons.Filled.LocationOn, stringResource(R.string.permission_location), stringResource(R.string.permission_location_desc), hasLocationPermission)
            Spacer(modifier = Modifier.height(6.dp))
            RuntimePermItem(Icons.Filled.Contacts, stringResource(R.string.permission_contacts), stringResource(R.string.permission_contacts_desc), hasContactsPermission)
            Spacer(modifier = Modifier.height(6.dp))
            RuntimePermItem(Icons.Filled.Call, stringResource(R.string.permission_phone), stringResource(R.string.permission_phone_desc), hasPhonePermission)
            Spacer(modifier = Modifier.height(6.dp))
            RuntimePermItem(Icons.Filled.Sms, stringResource(R.string.permission_sms), stringResource(R.string.permission_sms_desc), hasSmsPermission)
            Spacer(modifier = Modifier.height(6.dp))
            RuntimePermItem(Icons.Filled.Storage, stringResource(R.string.permission_storage), stringResource(R.string.permission_storage_desc), hasStoragePermission)

            Spacer(modifier = Modifier.height(24.dp))

            if (totalGranted >= totalPermissions) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = AGISuccess.copy(alpha = 0.1f)),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = AGISuccess, modifier = Modifier.size(28.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                stringResource(R.string.all_permissions_granted),
                                color = AGISuccess,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                            Text(
                                stringResource(R.string.all_permissions_granted_desc),
                                color = AGITextSecondary,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAdbTutorial) {
        AdbTutorialDialog(onDismiss = { showAdbTutorial = false })
    }
}

@Composable
private fun PermCard(
    icon: ImageVector,
    title: String,
    desc: String,
    granted: Boolean,
    showAction: Boolean = !granted,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (granted) AGISuccess.copy(alpha = 0.06f) else MaterialTheme.colorScheme.surface
        ),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = if (granted) AGISuccess else AGIPrimary, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text(title, fontWeight = FontWeight.Bold, color = if (granted) AGISuccess else AGIText, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Icon(
                    if (granted) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                    contentDescription = null,
                    tint = if (granted) AGISuccess else AGIWarning,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(desc, color = AGITextSecondary, fontSize = 11.sp)
            if (showAction) {
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = onClick,
                    colors = ButtonDefaults.buttonColors(containerColor = AGIPrimary, contentColor = Color.White),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Text(stringResource(R.string.open_settings), fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun RuntimePermItem(
    icon: ImageVector,
    title: String,
    desc: String,
    granted: Boolean
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (granted) AGISuccess.copy(alpha = 0.06f) else MaterialTheme.colorScheme.surface
        ),
        shape = RoundedCornerShape(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = if (granted) AGISuccess else AGITextSecondary, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Medium, color = if (granted) AGISuccess else AGIText, fontSize = 13.sp)
                Text(desc, color = AGITextSecondary, fontSize = 10.sp)
            }
            Icon(
                if (granted) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                contentDescription = null,
                tint = if (granted) AGISuccess else AGIWarning,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

private fun checkPerm(context: Context, permission: String): Boolean {
    return context.checkSelfPermission(permission) == android.content.pm.PackageManager.PERMISSION_GRANTED
}

private fun checkStoragePerm(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        android.os.Environment.isExternalStorageManager()
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        context.checkSelfPermission(android.Manifest.permission.READ_MEDIA_IMAGES) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
    } else {
        context.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
    }
}

private fun isAccessibilityServiceEnabled(context: Context): Boolean {
    val cn = ComponentName(context, "ai.frankenai.nativeapp.agent.accessibility.FrankenAIAccessibilityService")
    val enabledServices = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
    ) ?: return false

    val colonSplitter = TextUtils.SimpleStringSplitter(':')
    colonSplitter.setString(enabledServices)
    while (colonSplitter.hasNext()) {
        val componentStr = colonSplitter.next()
        if (componentStr.equals(cn.flattenToString(), ignoreCase = true)) {
            return true
        }
    }
    return false
}

private fun tryAutoStartSettings(context: Context) {
    RuntimeLogger.i("PermissionGuide", "[权限引导] 尝试打开自启动设�?)
    
    val manufacturer = Build.MANUFACTURER.lowercase()
    RuntimeLogger.i("PermissionGuide", "[权限引导] 设备厂商: $manufacturer")
    
    val intent = when {
        manufacturer.contains("xiaomi") || manufacturer.contains("redmi") -> {
            Intent().setComponent(ComponentName(
                "com.miui.securitycenter",
                "com.miui.permcenter.autostart.AutoStartManagementActivity"
            ))
        }
        manufacturer.contains("huawei") || manufacturer.contains("honor") -> {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        }
        manufacturer.contains("oppo") || manufacturer.contains("oneplus") -> {
            Intent().setComponent(ComponentName(
                "com.coloros.safecenter",
                "com.coloros.safecenter.permission.startup.StartupAppListActivity"
            ))
        }
        manufacturer.contains("vivo") -> {
            Intent().setComponent(ComponentName(
                "com.vivo.permissionmanager",
                "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"
            ))
        }
        manufacturer.contains("samsung") -> {
            Intent().setComponent(ComponentName(
                "com.samsung.android.lool",
                "com.samsung.android.sm.ui.battery.BatteryActivity"
            ))
        }
        else -> {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        }
    }
    
    try {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        RuntimeLogger.i("PermissionGuide", "[权限引导] 成功跳转自启动设�?)
    } catch (e: Exception) {
        RuntimeLogger.w("PermissionGuide", "[权限引导] 跳转失败，使用备用方�? ${e.message}")
        try {
            val fallbackIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallbackIntent)
        } catch (e2: Exception) {
            RuntimeLogger.e("PermissionGuide", "[权限引导] 备用方案也失�? ${e2.message}")
        }
    }
}

@Composable
private fun AdbTutorialDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Terminal, contentDescription = null, tint = AGIPrimary, modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.adb_tutorial_title_text), color = AGIPrimary, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.adb_tutorial_desc_text), color = AGITextSecondary, fontSize = 13.sp, lineHeight = 20.sp)

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.adb_step1), color = AGIPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.adb_tutorial_step1), color = AGITextSecondary, fontSize = 13.sp, lineHeight = 20.sp)
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.adb_step2), color = AGIPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.adb_tutorial_step2), color = AGITextSecondary, fontSize = 13.sp, lineHeight = 20.sp)
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.adb_step3), color = AGIPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.adb_tutorial_step3), color = AGITextSecondary, fontSize = 13.sp, lineHeight = 20.sp)
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.adb_step4), color = AGIPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.adb_tutorial_step4), color = AGITextSecondary, fontSize = 13.sp, lineHeight = 20.sp)
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.adb_step5), color = AGIPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.adb_tutorial_step5), color = AGITextSecondary, fontSize = 13.sp, lineHeight = 20.sp)
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = AGIPrimary.copy(alpha = 0.08f)),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(stringResource(R.string.adb_tutorial_summary), color = AGITextSecondary, fontSize = 13.sp, lineHeight = 20.sp)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.got_it), color = AGIPrimary, fontWeight = FontWeight.Bold)
            }
        }
    )
}
