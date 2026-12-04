package com.paperclear.scanner

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.paperclear.scanner.camera.CameraCaptureScreen
import com.paperclear.scanner.data.ScanDestination
import com.paperclear.scanner.ui.EditScreen
import com.paperclear.scanner.ui.HomeScreen
import com.paperclear.scanner.ui.PrivacyScreen
import com.paperclear.scanner.ui.theme.PaperClearTheme

class MainActivity : ComponentActivity() {

    private val viewModel: ScanViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PaperClearTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val state by viewModel.state.collectAsStateWithLifecycle()
                    when (state.destination) {
                        ScanDestination.Home -> HomeScreen(
                            pages = state.pages,
                            isProcessing = state.isProcessing,
                            statusMessage = state.statusMessage,
                            pendingShare = state.pendingShare,
                            onDismissMessage = viewModel::dismissMessage,
                            onShareConsumed = viewModel::consumeShare,
                            onOpenCamera = viewModel::openCamera,
                            onImportUri = viewModel::onGalleryPicked,
                            onEditPage = viewModel::editPage,
                            onDeletePage = viewModel::deletePage,
                            onClearSession = viewModel::clearSession,
                            onExportPdf = viewModel::exportPdf,
                            onSharePdf = viewModel::sharePdf,
                            onOpenPrivacy = viewModel::openPrivacy
                        )

                        ScanDestination.Camera -> CameraCaptureScreen(
                            onBack = viewModel::goHome,
                            onCapture = viewModel::onCaptureSaved
                        )

                        is ScanDestination.Edit -> {
                            val source = state.draftSource
                            val corners = state.draftCorners
                            if (source == null || corners == null) {
                                HomeScreen(
                                    pages = state.pages,
                                    isProcessing = state.isProcessing,
                                    statusMessage = state.statusMessage,
                                    pendingShare = state.pendingShare,
                                    onDismissMessage = viewModel::dismissMessage,
                                    onShareConsumed = viewModel::consumeShare,
                                    onOpenCamera = viewModel::openCamera,
                                    onImportUri = viewModel::onGalleryPicked,
                                    onEditPage = viewModel::editPage,
                                    onDeletePage = viewModel::deletePage,
                                    onClearSession = viewModel::clearSession,
                                    onExportPdf = viewModel::exportPdf,
                                    onSharePdf = viewModel::sharePdf,
                                    onOpenPrivacy = viewModel::openPrivacy
                                )
                            } else {
                                EditScreen(
                                    source = source,
                                    corners = corners,
                                    mode = state.draftMode,
                                    preview = state.draftPreview,
                                    isProcessing = state.isProcessing,
                                    pendingShare = state.pendingShare,
                                    onBack = viewModel::goHome,
                                    onCornerMove = viewModel::updateCorner,
                                    onModeChange = viewModel::setEnhanceMode,
                                    onApplyCorners = viewModel::reprocessPreview,
                                    onAutoDetect = viewModel::autoDetectCorners,
                                    onResetCorners = viewModel::resetCorners,
                                    onAccept = viewModel::acceptPage,
                                    onExportPng = viewModel::exportCurrentPng,
                                    onSharePreview = viewModel::shareCurrentPreview,
                                    onShareConsumed = viewModel::consumeShare
                                )
                            }
                        }

                        ScanDestination.Privacy -> PrivacyScreen(onBack = viewModel::goHome)
                    }
                }
            }
        }
    }
}
