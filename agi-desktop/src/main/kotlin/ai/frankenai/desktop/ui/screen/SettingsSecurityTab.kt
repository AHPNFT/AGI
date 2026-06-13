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

import ai.frankenai.desktop.agent.security.SandboxSecurity
import ai.frankenai.desktop.util.string
import ai.frankenai.desktop.agent.security.PermissionManager
import ai.frankenai.desktop.util.Strings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState

@Composable
internal fun SecurityTab(
    securityLevel: SandboxSecurity.SecurityLevel,
    onSecurityLevelChange: (SandboxSecurity.SecurityLevel) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { SectionHeader("Security Level") }
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SandboxSecurity.SecurityLevel.entries.forEach { level ->
                        val desc = when(level) {
                            SandboxSecurity.SecurityLevel.UNRESTRICTED -> "No restrictions. All tools and commands allowed."
                            SandboxSecurity.SecurityLevel.STANDARD -> "System paths protected. Dangerous commands blocked."
                            SandboxSecurity.SecurityLevel.STRICT -> "Maximum security. Command chaining blocked. Restricted tools disabled."
                        }
                        val icon = when(level) {
                            SandboxSecurity.SecurityLevel.UNRESTRICTED -> Icons.Default.LockOpen
                            SandboxSecurity.SecurityLevel.STANDARD -> Icons.Default.VerifiedUser
                            SandboxSecurity.SecurityLevel.STRICT -> Icons.Default.GppGood
                        }
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = securityLevel == level, onClick = { onSecurityLevelChange(level) })
                            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = when(level) {
                                SandboxSecurity.SecurityLevel.UNRESTRICTED -> MaterialTheme.colorScheme.error
                                SandboxSecurity.SecurityLevel.STANDARD -> MaterialTheme.colorScheme.primary
                                SandboxSecurity.SecurityLevel.STRICT -> MaterialTheme.colorScheme.tertiary
                            })
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(level.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
        item { SectionHeader("Security Features") }
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    val features = listOf(
                        "Dangerous command blocking" to true,
                        "System path protection" to true,
                        "Tool permission management" to true,
                        "Command chaining restriction (strict)" to (securityLevel == SandboxSecurity.SecurityLevel.STRICT),
                        "Elevated privilege blocking (strict)" to (securityLevel == SandboxSecurity.SecurityLevel.STRICT)
                    )
                    features.forEach { (feature, enabled) ->
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (enabled) Icons.Default.CheckCircle else Icons.Default.Circle, contentDescription = null, modifier = Modifier.size(16.dp), tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(feature, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(32.dp)) }
    }
}
