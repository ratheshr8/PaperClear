package com.paperclear.scanner.ui

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.paperclear.scanner.export.SharePayload

@Composable
fun ShareLaunchEffect(
    pendingShare: SharePayload?,
    onConsumed: () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(pendingShare) {
        val share = pendingShare ?: return@LaunchedEffect
        val send = Intent(Intent.ACTION_SEND).apply {
            type = share.mimeType
            putExtra(Intent.EXTRA_STREAM, share.uri)
            putExtra(Intent.EXTRA_SUBJECT, share.displayName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = android.content.ClipData.newUri(
                context.contentResolver,
                share.displayName,
                share.uri
            )
        }
        context.startActivity(Intent.createChooser(send, share.chooserTitle))
        onConsumed()
    }
}
