package com.paperclear.scanner.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacyScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Why PaperClear is private") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
        ) {
            Text(
                "Built for people who do not trust cloud document scanners.",
                style = MaterialTheme.typography.headlineMedium
            )
            Spacer(Modifier.height(16.dp))
            PrivacyPoint(
                title = "No internet permission",
                body = "The Android manifest does not request INTERNET. The app cannot open network sockets under normal install conditions."
            )
            PrivacyPoint(
                title = "On-device processing only",
                body = "Perspective correction, contrast cleanup, and black-and-white print mode all run locally with Android graphics APIs. No Google ML Kit document API. No third-party scan cloud."
            )
            PrivacyPoint(
                title = "You own the files",
                body = "PDFs go to Downloads/PaperClear and PNGs to Pictures/PaperClear on your phone. There is no account, analytics SDK, ad network, or crash reporter bundled in."
            )
            PrivacyPoint(
                title = "Camera for capture only",
                body = "Camera access is used to photograph pages. Photos are written to app cache, enhanced, then saved where you export them."
            )
            PrivacyPoint(
                title = "Open to audit",
                body = "The full source for this app lives in this repository. Read the permissions, the processing code, and the export path before you install a release build."
            )
        }
    }
}

@Composable
private fun PrivacyPoint(title: String, body: String) {
    Text(title, style = MaterialTheme.typography.titleLarge)
    Spacer(Modifier.height(6.dp))
    Text(
        body,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(18.dp))
}
