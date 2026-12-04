package com.paperclear.scanner.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import com.google.accompanist.permissions.shouldShowRationale
import com.paperclear.scanner.data.ScannedPage
import com.paperclear.scanner.export.SharePayload

@OptIn(ExperimentalMaterial3Api::class, ExperimentalPermissionsApi::class)
@Composable
fun HomeScreen(
    pages: List<ScannedPage>,
    isProcessing: Boolean,
    statusMessage: String?,
    pendingShare: SharePayload?,
    onDismissMessage: () -> Unit,
    onShareConsumed: () -> Unit,
    onOpenCamera: () -> Unit,
    onImportUri: (android.net.Uri) -> Unit,
    onEditPage: (String) -> Unit,
    onDeletePage: (String) -> Unit,
    onClearSession: () -> Unit,
    onExportPdf: () -> Unit,
    onSharePdf: () -> Unit,
    onOpenPrivacy: () -> Unit
) {
    val snackbar = remember { SnackbarHostState() }
    val cameraPermission = rememberPermissionState(android.Manifest.permission.CAMERA)
    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) onImportUri(uri)
    }

    LaunchedEffect(statusMessage) {
        val message = statusMessage ?: return@LaunchedEffect
        snackbar.showSnackbar(message)
        onDismissMessage()
    }
    ShareLaunchEffect(pendingShare = pendingShare, onConsumed = onShareConsumed)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("PaperClear") },
                actions = {
                    IconButton(onClick = onOpenPrivacy) {
                        Icon(Icons.Outlined.Info, contentDescription = "Privacy")
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            ) {
                HeroBanner()

                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                    TrustRow()
                    Spacer(Modifier.height(18.dp))

                    if (!cameraPermission.status.isGranted) {
                        PermissionCard(
                            rationale = cameraPermission.status.shouldShowRationale,
                            onRequest = { cameraPermission.launchPermissionRequest() }
                        )
                        Spacer(Modifier.height(14.dp))
                    }

                    Button(
                        onClick = {
                            if (cameraPermission.status.isGranted) onOpenCamera()
                            else cameraPermission.launchPermissionRequest()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.DocumentScanner, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Scan a page")
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { galleryLauncher.launch("image/*") },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Import from gallery")
                    }

                    Spacer(Modifier.height(28.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "Current scan",
                            style = MaterialTheme.typography.headlineMedium,
                            modifier = Modifier.weight(1f)
                        )
                        if (pages.isNotEmpty()) {
                            TextButton(onClick = onClearSession) { Text("Clear") }
                        }
                    }
                    Text(
                        if (pages.isEmpty()) {
                            "No pages yet. Capture a document under even light for the sharpest print."
                        } else {
                            "${pages.size} page${if (pages.size == 1) "" else "s"} ready — processed only on this phone."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(Modifier.height(14.dp))

                    if (pages.isEmpty()) {
                        EmptyPagesCard()
                    } else {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(end = 8.dp)
                        ) {
                            itemsIndexed(pages, key = { _, page -> page.id }) { index, page ->
                                PageThumb(
                                    index = index + 1,
                                    page = page,
                                    onEdit = { onEditPage(page.id) },
                                    onDelete = { onDeletePage(page.id) }
                                )
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        Button(
                            onClick = onExportPdf,
                            enabled = !isProcessing,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Save printable PDF")
                        }
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = onSharePdf,
                            enabled = !isProcessing,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Share PDF to other apps")
                        }
                    }
                    Spacer(Modifier.height(32.dp))
                }
            }

            if (isProcessing) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.28f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
        }
    }
}

@Composable
private fun HeroBanner() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(220.dp)
            .background(
                Brush.linearGradient(
                    listOf(
                        Color(0xFF1E4634),
                        Color(0xFF2F6B4F),
                        Color(0xFF0F1419)
                    )
                )
            )
            .padding(24.dp)
    ) {
        Column(modifier = Modifier.align(Alignment.BottomStart)) {
            Text(
                "PaperClear",
                style = MaterialTheme.typography.displayLarge,
                color = Color(0xFFF3F0E8)
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Print-ready document photos. No cloud. No account. No tracking.",
                style = MaterialTheme.typography.bodyLarge,
                color = Color(0xFFD7DED6)
            )
        }
    }
}

@Composable
private fun TrustRow() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(14.dp)
    ) {
        Icon(
            Icons.Default.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.width(10.dp))
        Text(
            "This app declares no internet permission. Scans stay on your device.",
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

@Composable
private fun PermissionCard(rationale: Boolean, onRequest: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("Camera access needed", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(6.dp))
            Text(
                if (rationale) {
                    "Camera is used only to photograph documents. Nothing is uploaded."
                } else {
                    "Allow camera access to capture pages for local print-ready scans."
                },
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(10.dp))
            FilledTonalButton(onClick = onRequest) { Text("Allow camera") }
        }
    }
}

@Composable
private fun EmptyPagesCard() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(160.dp)
            .border(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                RoundedCornerShape(16.dp)
            )
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            "Pages you scan will appear here as a private multi-page document.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun PageThumb(
    index: Int,
    page: ScannedPage,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .width(132.dp)
                .height(176.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
        ) {
            Image(
                bitmap = page.processedBitmap.asImageBitmap(),
                contentDescription = "Page $index",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(8.dp)
            )
            Text(
                "$index",
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF1E4634))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
        Row {
            TextButton(onClick = onEdit) {
                Text("Edit", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = "Delete page")
            }
        }
    }
}
