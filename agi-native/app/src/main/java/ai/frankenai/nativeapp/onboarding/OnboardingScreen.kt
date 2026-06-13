package ai.frankenai.nativeapp.onboarding

import ai.frankenai.nativeapp.R
import ai.frankenai.nativeapp.agent.permissions.RootCheckResult
import ai.frankenai.nativeapp.agent.permissions.RootManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Image
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import ai.frankenai.nativeapp.overlay.FloatingBallService
import ai.frankenai.nativeapp.service.FrankenAIForegroundService
import ai.frankenai.nativeapp.ui.theme.AGIPrimary
import ai.frankenai.nativeapp.ui.theme.AGISuccess
import ai.frankenai.nativeapp.ui.theme.AGIText
import ai.frankenai.nativeapp.ui.theme.AGITextSecondary
import ai.frankenai.nativeapp.ui.theme.AGIWarning

private enum class OnboardingStep(val index: Int) {
    Welcome(0),
    RootPermission(1),
    SystemPermissions(2),
    RuntimePermissions(3),
    AutoStart(4),
    Done(5)
}

@Composable
fun OnboardingScreen(
    onComplete: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var currentStep by remember { mutableIntStateOf(0) }
    var refreshKey by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshKey++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val totalSteps = OnboardingStep.entries.size - 1
    val progress = (currentStep.toFloat() / totalSteps).coerceIn(0f, 1f)

    val isIgnoringBattery = remember(refreshKey) { isIgnoringBatteryOptimizations(context) }
    val hasOverlayPermission = remember(refreshKey) { Settings.canDrawOverlays(context) }
    val isAccessibilityEnabled = remember(refreshKey) { isAccessibilityServiceEnabled(context) }
    val hasNotificationPermission = remember(refreshKey) { hasNotificationAccess(context) }
    val hasAppListPermission = remember(refreshKey) { checkAppListPermission(context) }

    val hasCameraPermission = remember(refreshKey) { checkRuntimePermission(context, android.Manifest.permission.CAMERA) }
    val hasMicrophonePermission = remember(refreshKey) { checkRuntimePermission(context, android.Manifest.permission.RECORD_AUDIO) }
    val hasLocationPermission = remember(refreshKey) { checkRuntimePermission(context, android.Manifest.permission.ACCESS_FINE_LOCATION) }
    val hasContactsPermission = remember(refreshKey) { checkRuntimePermission(context, android.Manifest.permission.READ_CONTACTS) }
    val hasPhonePermission = remember(refreshKey) { checkRuntimePermission(context, android.Manifest.permission.CALL_PHONE) }
    val hasSmsPermission = remember(refreshKey) { checkRuntimePermission(context, android.Manifest.permission.SEND_SMS) }
    val hasStoragePermission = remember(refreshKey) { checkStoragePermission(context) }
    val isDeviceRooted = remember(refreshKey) { RootManager.isDeviceRooted() }
    var rootGranted by remember { mutableIntStateOf(0) }
    val hasRootAccess = remember(rootGranted) {
        if (!isDeviceRooted) false
        else RootManager.requestRootAccess() is RootCheckResult.Granted
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Top
    ) {
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
            color = AGIPrimary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )

        when (currentStep) {
            OnboardingStep.Welcome.index -> WelcomeStep()
            OnboardingStep.RootPermission.index -> RootPermissionStep(
                isDeviceRooted = isDeviceRooted,
                hasRootAccess = hasRootAccess,
                onRequestRoot = { rootGranted++ }
            )
            OnboardingStep.SystemPermissions.index -> SystemPermissionsStep(
                isAccessibilityEnabled = isAccessibilityEnabled,
                hasOverlayPermission = hasOverlayPermission,
                isIgnoringBattery = isIgnoringBattery,
                hasNotificationPermission = hasNotificationPermission,
                hasAppListPermission = hasAppListPermission
            )
            OnboardingStep.RuntimePermissions.index -> RuntimePermissionsStep(
                hasCameraPermission = hasCameraPermission,
                hasMicrophonePermission = hasMicrophonePermission,
                hasLocationPermission = hasLocationPermission,
                hasContactsPermission = hasContactsPermission,
                hasPhonePermission = hasPhonePermission,
                hasSmsPermission = hasSmsPermission,
                hasStoragePermission = hasStoragePermission
            )
            OnboardingStep.AutoStart.index -> AutoStartStep()
            OnboardingStep.Done.index -> DoneStep()
        }

        Spacer(modifier = Modifier.weight(1f))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (currentStep > 0) {
                OutlinedButton(
                    onClick = { currentStep-- },
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = AGITextSecondary
                    )
                ) {
                    Text(stringResource(R.string.previous), color = AGITextSecondary)
                }
            } else {
                Spacer(modifier = Modifier.width(1.dp))
            }

            Button(
                onClick = {
                    if (currentStep < OnboardingStep.Done.index) {
                        currentStep++
                    } else {
                        FrankenAIForegroundService.start(context)
                        if (hasOverlayPermission) {
                            val intent = Intent(context, FloatingBallService::class.java)
                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                context.startForegroundService(intent)
                            } else {
                                context.startService(intent)
                            }
                        }
                        onComplete()
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = AGIPrimary,
                    contentColor = Color.White
                )
            ) {
                Text(if (currentStep == OnboardingStep.Done.index) stringResource(R.string.launch_agi) else stringResource(R.string.next))
            }
        }
    }
}

@Composable
private fun RootPermissionStep(
    isDeviceRooted: Boolean,
    hasRootAccess: Boolean,
    onRequestRoot: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
    ) {
        Text(
            stringResource(R.string.root_permission_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = AGIText
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            stringResource(R.string.root_permission_desc),
            style = MaterialTheme.typography.bodySmall,
            color = AGITextSecondary
        )
        Spacer(modifier = Modifier.height(16.dp))

        if (hasRootAccess) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = AGISuccess.copy(alpha = 0.1f)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = AGISuccess, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        stringResource(R.string.root_already_granted),
                        color = AGISuccess,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }
        } else if (isDeviceRooted) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = AGIWarning.copy(alpha = 0.08f)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = AGIWarning, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            stringResource(R.string.root_available_not_granted),
                            fontWeight = FontWeight.Bold,
                            color = AGIWarning,
                            fontSize = 15.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.root_available_not_granted_desc),
                        color = AGITextSecondary,
                        fontSize = 13.sp
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = onRequestRoot,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AGIPrimary,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.height(40.dp)
                    ) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.grant_root_access), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Info, contentDescription = null, tint = AGITextSecondary, modifier = Modifier.size(22.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            stringResource(R.string.root_not_available),
                            fontWeight = FontWeight.Bold,
                            color = AGIText,
                            fontSize = 15.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.root_not_available_desc),
                        color = AGITextSecondary,
                        fontSize = 13.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            ),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    stringResource(R.string.root_benefits_title),
                    fontWeight = FontWeight.Bold,
                    color = AGIText,
                    fontSize = 14.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(stringResource(R.string.root_benefit_1), color = AGITextSecondary, fontSize = 13.sp)
                Text(stringResource(R.string.root_benefit_2), color = AGITextSecondary, fontSize = 13.sp)
                Text(stringResource(R.string.root_benefit_3), color = AGITextSecondary, fontSize = 13.sp)
                Text(stringResource(R.string.root_benefit_4), color = AGITextSecondary, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun WelcomeStep() {
    val context = LocalContext.current
    val versionName = remember {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0.0"
        } catch (_: Exception) {
            "1.0.0"
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(32.dp))
        Image(
            painter = painterResource(id = R.drawable.logo),
            contentDescription = "frankenAI Logo",
            modifier = Modifier.size(120.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            "frankenAI",
            style = MaterialTheme.typography.titleLarge,
            color = AGIPrimary,
            fontWeight = FontWeight.Bold,
            fontSize = 36.sp
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            "v$versionName",
            style = MaterialTheme.typography.bodySmall,
            color = AGITextSecondary,
            fontSize = 14.sp
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            stringResource(R.string.onboarding_title),
            style = MaterialTheme.typography.bodyLarge,
            color = AGIText
        )
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            stringResource(R.string.onboarding_description),
            style = MaterialTheme.typography.bodyMedium,
            color = AGITextSecondary
        )
        Spacer(modifier = Modifier.height(24.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            ),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    stringResource(R.string.onboarding_why_permissions),
                    fontWeight = FontWeight.Bold,
                    color = AGIText,
                    fontSize = 15.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(stringResource(R.string.onboarding_why_permissions_desc), color = AGITextSecondary, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun SystemPermissionsStep(
    isAccessibilityEnabled: Boolean,
    hasOverlayPermission: Boolean,
    isIgnoringBattery: Boolean,
    hasNotificationPermission: Boolean,
    hasAppListPermission: Boolean
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
    ) {
        Text(
            stringResource(R.string.onboarding_system_permissions),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = AGIText
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            stringResource(R.string.onboarding_system_permissions_desc),
            style = MaterialTheme.typography.bodySmall,
            color = AGITextSecondary
        )
        Spacer(modifier = Modifier.height(16.dp))

        PermissionCard(
            icon = Icons.Filled.TouchApp,
            title = stringResource(R.string.accessibility_service),
            description = stringResource(R.string.onboarding_accessibility_desc),
            isDone = isAccessibilityEnabled,
            onAction = {
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            }
        )

        Spacer(modifier = Modifier.height(10.dp))

        PermissionCard(
            icon = Icons.Filled.Memory,
            title = stringResource(R.string.overlay_permission),
            description = stringResource(R.string.onboarding_overlay_desc),
            isDone = hasOverlayPermission,
            onAction = {
                context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                })
            }
        )

        Spacer(modifier = Modifier.height(10.dp))

        PermissionCard(
            icon = Icons.Filled.BatteryAlert,
            title = stringResource(R.string.battery_optimization),
            description = stringResource(R.string.onboarding_battery_desc),
            isDone = isIgnoringBattery,
            onAction = {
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

        Spacer(modifier = Modifier.height(10.dp))

        PermissionCard(
            icon = Icons.Filled.Notifications,
            title = stringResource(R.string.notification_permission),
            description = stringResource(R.string.onboarding_notification_desc),
            isDone = hasNotificationPermission,
            onAction = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                } else {
                    context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                        putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                }
            }
        )

        Spacer(modifier = Modifier.height(10.dp))

        PermissionCard(
            icon = Icons.Filled.PhoneAndroid,
            title = stringResource(R.string.app_list_permission),
            description = stringResource(R.string.onboarding_app_list_desc),
            isDone = hasAppListPermission,
            onAction = {
                try {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.parse("package:${context.packageName}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                } catch (_: Exception) {}
            }
        )
    }
}

@Composable
private fun RuntimePermissionsStep(
    hasCameraPermission: Boolean,
    hasMicrophonePermission: Boolean,
    hasLocationPermission: Boolean,
    hasContactsPermission: Boolean,
    hasPhonePermission: Boolean,
    hasSmsPermission: Boolean,
    hasStoragePermission: Boolean
) {
    val context = LocalContext.current
    var requestTriggered by remember { mutableIntStateOf(0) }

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
        requestTriggered++
    }

    val storageSettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { _ ->
        requestTriggered++
    }

    val allRuntimeGranted = hasCameraPermission && hasMicrophonePermission &&
            hasLocationPermission && hasContactsPermission &&
            hasPhonePermission && hasSmsPermission && hasStoragePermission

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
    ) {
        Text(
            stringResource(R.string.onboarding_runtime_permissions),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = AGIText
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            stringResource(R.string.onboarding_runtime_permissions_desc),
            style = MaterialTheme.typography.bodySmall,
            color = AGITextSecondary
        )
        Spacer(modifier = Modifier.height(16.dp))

        if (allRuntimeGranted) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = AGISuccess.copy(alpha = 0.1f)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = AGISuccess, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        stringResource(R.string.all_runtime_granted),
                        color = AGISuccess,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }
        } else {
            Button(
                onClick = {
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
                colors = ButtonDefaults.buttonColors(
                    containerColor = AGIPrimary,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.grant_all_runtime), fontWeight = FontWeight.Bold)
            }

            Spacer(modifier = Modifier.height(16.dp))
        }

        RuntimePermissionItem(
            icon = Icons.Filled.CameraAlt,
            title = stringResource(R.string.permission_camera),
            description = stringResource(R.string.permission_camera_desc),
            isGranted = hasCameraPermission
        )

        Spacer(modifier = Modifier.height(8.dp))

        RuntimePermissionItem(
            icon = Icons.Filled.Mic,
            title = stringResource(R.string.permission_microphone),
            description = stringResource(R.string.permission_microphone_desc),
            isGranted = hasMicrophonePermission
        )

        Spacer(modifier = Modifier.height(8.dp))

        RuntimePermissionItem(
            icon = Icons.Filled.LocationOn,
            title = stringResource(R.string.permission_location),
            description = stringResource(R.string.permission_location_desc),
            isGranted = hasLocationPermission
        )

        Spacer(modifier = Modifier.height(8.dp))

        RuntimePermissionItem(
            icon = Icons.Filled.Contacts,
            title = stringResource(R.string.permission_contacts),
            description = stringResource(R.string.permission_contacts_desc),
            isGranted = hasContactsPermission
        )

        Spacer(modifier = Modifier.height(8.dp))

        RuntimePermissionItem(
            icon = Icons.Filled.Call,
            title = stringResource(R.string.permission_phone),
            description = stringResource(R.string.permission_phone_desc),
            isGranted = hasPhonePermission
        )

        Spacer(modifier = Modifier.height(8.dp))

        RuntimePermissionItem(
            icon = Icons.Filled.Sms,
            title = stringResource(R.string.permission_sms),
            description = stringResource(R.string.permission_sms_desc),
            isGranted = hasSmsPermission
        )

        Spacer(modifier = Modifier.height(8.dp))

        RuntimePermissionItem(
            icon = Icons.Filled.Storage,
            title = stringResource(R.string.permission_storage),
            description = stringResource(R.string.permission_storage_desc),
            isGranted = hasStoragePermission
        )
    }
}

@Composable
private fun AutoStartStep() {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
    ) {
        Text(
            stringResource(R.string.onboarding_autostart_title),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = AGIText
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            stringResource(R.string.onboarding_autostart_desc),
            style = MaterialTheme.typography.bodySmall,
            color = AGITextSecondary
        )
        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = { tryAutoStartSettings(context) },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = AGIPrimary,
                contentColor = Color.White
            ),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text(stringResource(R.string.open_auto_start_settings))
        }

        Spacer(modifier = Modifier.height(16.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    stringResource(R.string.brand_settings_tips),
                    fontWeight = FontWeight.Bold,
                    color = AGIText
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(stringResource(R.string.tip_xiaomi), color = AGITextSecondary, fontSize = 13.sp)
                Text(stringResource(R.string.tip_huawei), color = AGITextSecondary, fontSize = 13.sp)
                Text(stringResource(R.string.tip_oppo), color = AGITextSecondary, fontSize = 13.sp)
                Text(stringResource(R.string.tip_vivo), color = AGITextSecondary, fontSize = 13.sp)
                Text(stringResource(R.string.tip_samsung), color = AGITextSecondary, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun DoneStep() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(32.dp))
        Icon(
            Icons.Filled.CheckCircle,
            contentDescription = null,
            modifier = Modifier.size(80.dp),
            tint = AGISuccess
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            stringResource(R.string.onboarding_complete),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = AGISuccess
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            stringResource(R.string.onboarding_done_desc),
            style = MaterialTheme.typography.bodyLarge,
            color = AGITextSecondary,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
    }
}

@Composable
private fun PermissionCard(
    icon: ImageVector,
    title: String,
    description: String,
    isDone: Boolean,
    onAction: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isDone) AGISuccess.copy(alpha = 0.08f)
            else MaterialTheme.colorScheme.surface
        ),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = if (isDone) AGISuccess else AGIPrimary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (isDone) AGISuccess else AGIText,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    if (isDone) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                    contentDescription = null,
                    tint = if (isDone) AGISuccess else AGIWarning,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = AGITextSecondary,
                fontSize = 12.sp
            )
            if (!isDone) {
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onAction,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AGIPrimary,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.height(36.dp)
                ) {
                    Text(stringResource(R.string.open_settings), fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun RuntimePermissionItem(
    icon: ImageVector,
    title: String,
    description: String,
    isGranted: Boolean
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isGranted) AGISuccess.copy(alpha = 0.08f)
            else MaterialTheme.colorScheme.surface
        ),
        shape = RoundedCornerShape(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (isGranted) AGISuccess else AGITextSecondary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    fontWeight = FontWeight.Medium,
                    color = if (isGranted) AGISuccess else AGIText,
                    fontSize = 14.sp
                )
                Text(
                    description,
                    color = AGITextSecondary,
                    fontSize = 11.sp
                )
            }
            Icon(
                if (isGranted) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                contentDescription = null,
                tint = if (isGranted) AGISuccess else AGIWarning,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

private fun checkRuntimePermission(context: Context, permission: String): Boolean {
    return context.checkSelfPermission(permission) == android.content.pm.PackageManager.PERMISSION_GRANTED
}

private fun checkStoragePermission(context: Context): Boolean {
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

private fun checkAppListPermission(context: Context): Boolean {
    return try {
        val apps = context.packageManager.getInstalledApplications(0)
        apps.size > 0
    } catch (_: Exception) {
        false
    }
}

private fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

private fun isAccessibilityServiceEnabled(context: Context): Boolean {
    val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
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

private fun hasNotificationAccess(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
    return context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
}

private fun tryAutoStartSettings(context: Context) {
    val intents = listOf(
        Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")),
        Intent().setComponent(ComponentName("com.letv.android.letvsafe", "com.letv.android.letvsafe.AutobootManageActivity")),
        Intent().setComponent(ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity")),
        Intent().setComponent(ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity")),
        Intent().setComponent(ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity")),
        Intent().setComponent(ComponentName("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity")),
        Intent().setComponent(ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity")),
        Intent().setComponent(ComponentName("com.vivo.abe", "com.vivo.abe.ui.AbeClearActivity")),
        Intent().setComponent(ComponentName("com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity")),
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
    )

    for (intent in intents) {
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (context.packageManager.resolveActivity(intent, 0) != null) {
                context.startActivity(intent)
                return
            }
        } catch (_: Exception) {
            continue
        }
    }
}
