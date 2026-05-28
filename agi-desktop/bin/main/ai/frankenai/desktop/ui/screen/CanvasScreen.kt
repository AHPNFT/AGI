package ai.frankenai.desktop.ui.screen

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.awt.Desktop
import java.net.URI

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CanvasScreen(
    onBack: () -> Unit,
) {
    var url by remember { mutableStateOf("https://") }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Canvas") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            },
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                singleLine = true,
                placeholder = { Text("Enter URL...") },
            )

            Button(
                onClick = {
                    val loadUrl = url.trim().let {
                        if (it.isNotEmpty() && !it.startsWith("http")) "https://$it" else it
                    }
                    if (loadUrl.startsWith("http") && Desktop.isDesktopSupported()) {
                        Desktop.getDesktop().browse(URI.create(loadUrl))
                    }
                },
            ) {
                Text("Open")
            }

            Spacer(modifier = Modifier.width(8.dp))

            IconButton(
                onClick = {
                    val loadUrl = url.trim().let {
                        if (it.isNotEmpty() && !it.startsWith("http")) "https://$it" else it
                    }
                    if (loadUrl.startsWith("http") && Desktop.isDesktopSupported()) {
                        Desktop.getDesktop().browse(URI.create(loadUrl))
                    }
                },
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = "Refresh")
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "Canvas WebView\n\nEnter a URL above and click Open to browse.\nThe page will open in your system browser.\nEmbedded WebView requires JavaFX runtime.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
