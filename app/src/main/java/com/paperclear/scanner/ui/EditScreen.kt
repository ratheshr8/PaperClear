package com.paperclear.scanner.ui

import android.graphics.Bitmap
import android.graphics.PointF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.paperclear.scanner.data.EnhanceMode
import com.paperclear.scanner.data.Quad
import com.paperclear.scanner.export.SharePayload
import kotlin.math.hypot
import kotlin.math.min

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditScreen(
    source: Bitmap,
    corners: Quad,
    mode: EnhanceMode,
    preview: Bitmap?,
    isProcessing: Boolean,
    pendingShare: SharePayload?,
    onBack: () -> Unit,
    onCornerMove: (index: Int, point: PointF) -> Unit,
    onModeChange: (EnhanceMode) -> Unit,
    onApplyCorners: () -> Unit,
    onAutoDetect: () -> Unit,
    onResetCorners: () -> Unit,
    onAccept: () -> Unit,
    onExportPng: () -> Unit,
    onSharePreview: () -> Unit,
    onShareConsumed: () -> Unit
) {
    ShareLaunchEffect(pendingShare = pendingShare, onConsumed = onShareConsumed)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Refine for print") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = onSharePreview,
                        enabled = preview != null && !isProcessing
                    ) {
                        Icon(Icons.Default.Share, contentDescription = "Share")
                    }
                    IconButton(onClick = onExportPng) {
                        Icon(Icons.Default.Image, contentDescription = "Save PNG")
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
                .padding(16.dp)
        ) {
            Text(
                "Drag the four corners onto the page edges, then pick a print mode.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))

            CornerEditor(
                bitmap = source,
                corners = corners,
                onCornerMove = onCornerMove,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(320.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            )

            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(
                    onClick = onAutoDetect,
                    label = { Text("Auto edges") },
                    leadingIcon = { Icon(Icons.Default.AutoFixHigh, null, Modifier.size(18.dp)) }
                )
                AssistChip(
                    onClick = onResetCorners,
                    label = { Text("Reset") },
                    leadingIcon = { Icon(Icons.Default.RestartAlt, null, Modifier.size(18.dp)) }
                )
                AssistChip(
                    onClick = onApplyCorners,
                    label = { Text("Apply crop") }
                )
            }

            Spacer(Modifier.height(18.dp))
            Text("Print mode", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EnhanceMode.entries.forEach { item ->
                    FilterChip(
                        selected = mode == item,
                        onClick = { onModeChange(item) },
                        label = { Text(item.label) }
                    )
                }
            }
            Text(
                mode.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp)
            )

            Spacer(Modifier.height(16.dp))
            Text("Print preview", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(360.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White)
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (preview != null) {
                    Image(
                        bitmap = preview.asImageBitmap(),
                        contentDescription = "Processed preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp)
                    )
                }
                if (isProcessing) {
                    CircularProgressIndicator()
                }
            }

            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onAccept,
                enabled = !isProcessing && preview != null,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Check, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Add page to scan")
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onSharePreview,
                enabled = !isProcessing && preview != null,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Share, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Share page to other apps")
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
                Text("Cancel")
            }
        }
    }
}

@Composable
private fun CornerEditor(
    bitmap: Bitmap,
    corners: Quad,
    onCornerMove: (Int, PointF) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    var activeCorner by remember { mutableStateOf(-1) }

    BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) {
        val boxW = constraints.maxWidth.toFloat()
        val boxH = constraints.maxHeight.toFloat()
        val scale = min(boxW / bitmap.width, boxH / bitmap.height)
        val drawW = bitmap.width * scale
        val drawH = bitmap.height * scale
        val offsetX = (boxW - drawW) / 2f
        val offsetY = (boxH - drawH) / 2f

        fun toScreen(p: PointF) = Offset(offsetX + p.x * scale, offsetY + p.y * scale)
        fun toImage(o: Offset) = PointF(
            ((o.x - offsetX) / scale).coerceIn(0f, bitmap.width.toFloat()),
            ((o.y - offsetY) / scale).coerceIn(0f, bitmap.height.toFloat())
        )

        val points = listOf(corners.topLeft, corners.topRight, corners.bottomRight, corners.bottomLeft)
        val screenPoints = points.map { toScreen(it) }
        val handleRadius = with(density) { 18.dp.toPx() }

        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(corners, scale, offsetX, offsetY) {
                    detectDragGestures(
                        onDragStart = { start ->
                            activeCorner = screenPoints.indices.minByOrNull { index ->
                                hypot(
                                    (screenPoints[index].x - start.x).toDouble(),
                                    (screenPoints[index].y - start.y).toDouble()
                                )
                            }?.takeIf { index ->
                                hypot(
                                    (screenPoints[index].x - start.x).toDouble(),
                                    (screenPoints[index].y - start.y).toDouble()
                                ) < handleRadius * 1.8
                            } ?: -1
                        },
                        onDragEnd = { activeCorner = -1 },
                        onDragCancel = { activeCorner = -1 },
                        onDrag = { change, _ ->
                            val index = activeCorner
                            if (index >= 0) {
                                change.consume()
                                onCornerMove(index, toImage(change.position))
                            }
                        }
                    )
                }
        ) {
            val path = Path().apply {
                moveTo(screenPoints[0].x, screenPoints[0].y)
                lineTo(screenPoints[1].x, screenPoints[1].y)
                lineTo(screenPoints[2].x, screenPoints[2].y)
                lineTo(screenPoints[3].x, screenPoints[3].y)
                close()
            }
            drawPath(path, Color(0x662F6B4F))
            drawPath(path, Color.White, style = Stroke(width = 3f))
            screenPoints.forEachIndexed { index, point ->
                drawCircle(
                    color = if (index == activeCorner) Color(0xFFC6A15B) else Color.White,
                    radius = handleRadius,
                    center = point
                )
                drawCircle(
                    color = Color(0xFF2F6B4F),
                    radius = handleRadius * 0.45f,
                    center = point
                )
            }
        }
    }
}
