package com.paperclear.scanner.export

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.paperclear.scanner.data.ScannedPage
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ExportResult(
    val uri: Uri?,
    val displayName: String,
    val pageCount: Int,
    val mimeType: String
)

data class SharePayload(
    val uri: Uri,
    val mimeType: String,
    val displayName: String,
    val chooserTitle: String
)

object DocumentExporter {

    fun exportPdf(context: Context, pages: List<ScannedPage>): ExportResult {
        require(pages.isNotEmpty()) { "Nothing to export" }
        val name = "PaperClear_${timestamp()}.pdf"
        val uri = writeBytes(context, name, "application/pdf") { out ->
            writePdf(pages, out)
        }
        return ExportResult(uri, name, pages.size, "application/pdf")
    }

    fun exportPng(context: Context, page: ScannedPage): ExportResult {
        val name = "PaperClear_${timestamp()}.png"
        val uri = writeBytes(context, name, "image/png") { out ->
            page.processedBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        return ExportResult(uri, name, 1, "image/png")
    }

    fun prepareSharePdf(context: Context, pages: List<ScannedPage>): SharePayload {
        require(pages.isNotEmpty()) { "Nothing to share" }
        val name = "PaperClear_${timestamp()}.pdf"
        val file = File(context.cacheDir, name)
        FileOutputStream(file).use { writePdf(pages, it) }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return SharePayload(
            uri = uri,
            mimeType = "application/pdf",
            displayName = name,
            chooserTitle = "Share scan PDF"
        )
    }

    fun prepareSharePng(context: Context, bitmap: Bitmap): SharePayload {
        val name = "PaperClear_${timestamp()}.png"
        val file = File(context.cacheDir, name)
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return SharePayload(
            uri = uri,
            mimeType = "image/png",
            displayName = name,
            chooserTitle = "Share scan image"
        )
    }

    private fun writePdf(pages: List<ScannedPage>, out: java.io.OutputStream) {
        val pdf = PdfDocument()
        pages.forEachIndexed { index, page ->
            val bitmap = page.processedBitmap
            // Fit on A4 @ ~150 DPI (1240 x 1754) while preserving aspect.
            val pageWidth = 1240
            val pageHeight = 1754
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, index + 1).create()
            val pdfPage = pdf.startPage(pageInfo)
            val canvas = pdfPage.canvas

            val scale = minOf(
                pageWidth.toFloat() / bitmap.width,
                pageHeight.toFloat() / bitmap.height
            )
            val drawW = bitmap.width * scale
            val drawH = bitmap.height * scale
            val left = (pageWidth - drawW) / 2f
            val top = (pageHeight - drawH) / 2f
            canvas.drawColor(0xFFFFFFFF.toInt())
            canvas.drawBitmap(
                bitmap,
                null,
                android.graphics.RectF(left, top, left + drawW, top + drawH),
                null
            )
            pdf.finishPage(pdfPage)
        }
        pdf.writeTo(out)
        pdf.close()
    }

    private fun writeBytes(
        context: Context,
        displayName: String,
        mimeType: String,
        writer: (java.io.OutputStream) -> Unit
    ): Uri? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val collection = if (mimeType == "application/pdf") {
                MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    if (mimeType == "application/pdf") {
                        Environment.DIRECTORY_DOWNLOADS + "/PaperClear"
                    } else {
                        Environment.DIRECTORY_PICTURES + "/PaperClear"
                    }
                )
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(collection, values) ?: return null
            resolver.openOutputStream(uri)?.use(writer)
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            uri
        } else {
            val dir = File(
                Environment.getExternalStoragePublicDirectory(
                    if (mimeType == "application/pdf") Environment.DIRECTORY_DOWNLOADS
                    else Environment.DIRECTORY_PICTURES
                ),
                "PaperClear"
            )
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, displayName)
            FileOutputStream(file).use(writer)
            Uri.fromFile(file)
        }
    }

    private fun timestamp(): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
}
