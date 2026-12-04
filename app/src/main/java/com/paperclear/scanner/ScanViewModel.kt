package com.paperclear.scanner

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.PointF
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.paperclear.scanner.data.EnhanceMode
import com.paperclear.scanner.data.Quad
import com.paperclear.scanner.data.ScanDestination
import com.paperclear.scanner.data.ScannedPage
import com.paperclear.scanner.export.DocumentExporter
import com.paperclear.scanner.export.ExportResult
import com.paperclear.scanner.export.SharePayload
import com.paperclear.scanner.processing.DocumentProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class ScanUiState(
    val destination: ScanDestination = ScanDestination.Home,
    val pages: List<ScannedPage> = emptyList(),
    val draftSource: Bitmap? = null,
    val draftCorners: Quad? = null,
    val draftMode: EnhanceMode = EnhanceMode.PRINT_BW,
    val draftPreview: Bitmap? = null,
    val editingPageId: String? = null,
    val isProcessing: Boolean = false,
    val statusMessage: String? = null,
    val lastExport: ExportResult? = null,
    val pendingShare: SharePayload? = null
)

class ScanViewModel(application: Application) : AndroidViewModel(application) {

    private val _state = MutableStateFlow(ScanUiState())
    val state: StateFlow<ScanUiState> = _state.asStateFlow()

    fun goHome() = _state.update {
        it.copy(destination = ScanDestination.Home, statusMessage = null)
    }

    fun openCamera() = _state.update {
        it.copy(destination = ScanDestination.Camera, statusMessage = null)
    }

    fun openPrivacy() = _state.update {
        it.copy(destination = ScanDestination.Privacy)
    }

    fun dismissMessage() = _state.update { it.copy(statusMessage = null, lastExport = null) }

    fun consumeShare() = _state.update { it.copy(pendingShare = null) }

    fun onCaptureSaved(file: File) {
        viewModelScope.launch {
            _state.update { it.copy(isProcessing = true, statusMessage = "Preparing scan…") }
            try {
                val bitmap = withContext(Dispatchers.IO) { decodeOrientedBitmap(file) }
                beginEdit(bitmap, freshCapture = true)
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isProcessing = false,
                        statusMessage = "Could not open photo: ${e.message ?: "unknown error"}"
                    )
                }
            }
        }
    }

    fun onGalleryPicked(uri: Uri) {
        viewModelScope.launch {
            _state.update { it.copy(isProcessing = true, statusMessage = "Loading image…") }
            try {
                val bitmap = withContext(Dispatchers.IO) { decodeUri(uri) }
                beginEdit(bitmap, freshCapture = true)
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isProcessing = false,
                        statusMessage = "Could not import image: ${e.message ?: "unknown error"}"
                    )
                }
            }
        }
    }

    private suspend fun beginEdit(bitmap: Bitmap, freshCapture: Boolean) {
        val corners = withContext(Dispatchers.Default) {
            DocumentProcessor.detectDocumentCorners(bitmap)
        }
        val preview = withContext(Dispatchers.Default) {
            DocumentProcessor.process(bitmap, corners, EnhanceMode.PRINT_BW)
        }
        _state.update {
            it.copy(
                destination = ScanDestination.Edit(freshCapture = freshCapture),
                draftSource = bitmap,
                draftCorners = corners,
                draftMode = EnhanceMode.PRINT_BW,
                draftPreview = preview,
                editingPageId = null,
                isProcessing = false,
                statusMessage = null
            )
        }
    }

    fun editPage(pageId: String) {
        val page = _state.value.pages.firstOrNull { it.id == pageId } ?: return
        _state.update {
            it.copy(
                destination = ScanDestination.Edit(pageId = pageId),
                draftSource = page.sourceBitmap,
                draftCorners = page.corners,
                draftMode = page.enhanceMode,
                draftPreview = page.processedBitmap,
                editingPageId = pageId,
                statusMessage = null
            )
        }
    }

    fun updateCorner(index: Int, point: PointF) {
        val current = _state.value.draftCorners ?: return
        val next = when (index) {
            0 -> current.copy(topLeft = point)
            1 -> current.copy(topRight = point)
            2 -> current.copy(bottomRight = point)
            else -> current.copy(bottomLeft = point)
        }
        _state.update { it.copy(draftCorners = next) }
    }

    fun setEnhanceMode(mode: EnhanceMode) {
        val source = _state.value.draftSource ?: return
        val corners = _state.value.draftCorners ?: return
        _state.update { it.copy(draftMode = mode, isProcessing = true) }
        viewModelScope.launch {
            val preview = withContext(Dispatchers.Default) {
                DocumentProcessor.process(source, corners, mode)
            }
            _state.update { it.copy(draftPreview = preview, isProcessing = false) }
        }
    }

    fun reprocessPreview() {
        val source = _state.value.draftSource ?: return
        val corners = _state.value.draftCorners ?: return
        val mode = _state.value.draftMode
        _state.update { it.copy(isProcessing = true) }
        viewModelScope.launch {
            val preview = withContext(Dispatchers.Default) {
                DocumentProcessor.process(source, corners, mode)
            }
            _state.update { it.copy(draftPreview = preview, isProcessing = false) }
        }
    }

    fun resetCorners() {
        val source = _state.value.draftSource ?: return
        _state.update {
            it.copy(draftCorners = Quad.fullFrame(source.width, source.height))
        }
        reprocessPreview()
    }

    fun autoDetectCorners() {
        val source = _state.value.draftSource ?: return
        viewModelScope.launch {
            _state.update { it.copy(isProcessing = true) }
            val corners = withContext(Dispatchers.Default) {
                DocumentProcessor.detectDocumentCorners(source)
            }
            _state.update { it.copy(draftCorners = corners) }
            reprocessPreview()
        }
    }

    fun acceptPage() {
        val source = _state.value.draftSource ?: return
        val corners = _state.value.draftCorners ?: return
        val mode = _state.value.draftMode
        val editingId = _state.value.editingPageId

        viewModelScope.launch {
            _state.update { it.copy(isProcessing = true, statusMessage = "Finalizing page…") }
            val processed = withContext(Dispatchers.Default) {
                DocumentProcessor.process(source, corners, mode)
            }
            _state.update { state ->
                val page = ScannedPage(
                    id = editingId ?: java.util.UUID.randomUUID().toString(),
                    sourceBitmap = source,
                    corners = corners,
                    enhanceMode = mode,
                    processedBitmap = processed
                )
                val pages = if (editingId != null) {
                    state.pages.map { if (it.id == editingId) page else it }
                } else {
                    state.pages + page
                }
                state.copy(
                    pages = pages,
                    destination = ScanDestination.Home,
                    draftSource = null,
                    draftCorners = null,
                    draftPreview = null,
                    editingPageId = null,
                    isProcessing = false,
                    statusMessage = "Page saved locally (${pages.size} total)"
                )
            }
        }
    }

    fun deletePage(pageId: String) {
        _state.update { state ->
            state.copy(pages = state.pages.filterNot { it.id == pageId })
        }
    }

    fun clearSession() {
        _state.update {
            it.copy(
                pages = emptyList(),
                draftSource = null,
                draftCorners = null,
                draftPreview = null,
                editingPageId = null,
                statusMessage = "Session cleared"
            )
        }
    }

    fun exportPdf() {
        val pages = _state.value.pages
        if (pages.isEmpty()) {
            _state.update { it.copy(statusMessage = "Add at least one page first") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isProcessing = true, statusMessage = "Building PDF…") }
            try {
                val result = withContext(Dispatchers.IO) {
                    DocumentExporter.exportPdf(getApplication(), pages)
                }
                _state.update {
                    it.copy(
                        isProcessing = false,
                        lastExport = result,
                        statusMessage = "Saved ${result.displayName} to Downloads/PaperClear"
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isProcessing = false,
                        statusMessage = "Export failed: ${e.message ?: "unknown error"}"
                    )
                }
            }
        }
    }

    fun exportCurrentPng() {
        val preview = _state.value.draftPreview ?: return
        val source = _state.value.draftSource ?: return
        val corners = _state.value.draftCorners ?: return
        val mode = _state.value.draftMode
        viewModelScope.launch {
            _state.update { it.copy(isProcessing = true) }
            try {
                val page = ScannedPage(
                    sourceBitmap = source,
                    corners = corners,
                    enhanceMode = mode,
                    processedBitmap = preview
                )
                val result = withContext(Dispatchers.IO) {
                    DocumentExporter.exportPng(getApplication(), page)
                }
                _state.update {
                    it.copy(
                        isProcessing = false,
                        lastExport = result,
                        statusMessage = "Saved ${result.displayName} to Pictures/PaperClear"
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isProcessing = false,
                        statusMessage = "Export failed: ${e.message ?: "unknown error"}"
                    )
                }
            }
        }
    }

    fun sharePdf() {
        val pages = _state.value.pages
        if (pages.isEmpty()) {
            _state.update { it.copy(statusMessage = "Add at least one page first") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isProcessing = true, statusMessage = "Preparing share…") }
            try {
                val payload = withContext(Dispatchers.IO) {
                    DocumentExporter.prepareSharePdf(getApplication(), pages)
                }
                _state.update {
                    it.copy(
                        isProcessing = false,
                        pendingShare = payload,
                        statusMessage = null
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isProcessing = false,
                        statusMessage = "Share failed: ${e.message ?: "unknown error"}"
                    )
                }
            }
        }
    }

    fun shareCurrentPreview() {
        val preview = _state.value.draftPreview ?: return
        viewModelScope.launch {
            _state.update { it.copy(isProcessing = true, statusMessage = "Preparing share…") }
            try {
                val payload = withContext(Dispatchers.IO) {
                    DocumentExporter.prepareSharePng(getApplication(), preview)
                }
                _state.update {
                    it.copy(
                        isProcessing = false,
                        pendingShare = payload,
                        statusMessage = null
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isProcessing = false,
                        statusMessage = "Share failed: ${e.message ?: "unknown error"}"
                    )
                }
            }
        }
    }

    private fun decodeOrientedBitmap(file: File): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val sample = calculateInSampleSize(bounds.outWidth, bounds.outHeight, 4000)
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, opts)
            ?: error("Unable to decode capture")
        val exif = ExifInterface(file)
        val orientation = exif.getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
        }
        return if (matrix.isIdentity) decoded
        else Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    }

    private fun decodeUri(uri: Uri): Bitmap {
        val context = getApplication<Application>()
        val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                decoder.isMutableRequired = false
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            context.contentResolver.openInputStream(uri).use { input ->
                BitmapFactory.decodeStream(input)
            } ?: error("Unable to decode image")
        }
        // Cap huge gallery images for memory safety.
        val maxSide = 4000
        val longest = maxOf(bitmap.width, bitmap.height)
        return if (longest <= maxSide) bitmap
        else {
            val scale = maxSide.toFloat() / longest
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true
            )
        }
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxSide: Int): Int {
        var sample = 1
        var w = width
        var h = height
        while (w / sample > maxSide || h / sample > maxSide) {
            sample *= 2
        }
        return sample
    }
}
