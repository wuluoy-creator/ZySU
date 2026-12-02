package com.zying.zysu.ui.component

import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.component.*
import android.text.format.Formatter
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.zying.zysu.ui.util.DownloadProgress

@Composable
fun DownloadProgressDialog(
    title: String,
    message: String,
    progress: DownloadProgress,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val downloaded = Formatter.formatShortFileSize(context, progress.downloadedBytes)
    val status = progress.totalBytes?.takeIf { it > 0L }?.let { totalBytes ->
        val percent = ((progress.downloadedBytes * 100L) / totalBytes).coerceIn(0L, 100L)
        "$percent% · $downloaded / ${Formatter.formatShortFileSize(context, totalBytes)}"
    } ?: downloaded

    ModalPanel(
        onDismissRequest = onCancel,
        heading = { AppText(title) },
        body = {
            Column(Modifier.fillMaxWidth()) {
                AppText(message)
                Spacer(Modifier.height(16.dp))
                ProgressTrack(
                    progress = progress.fraction?.let { fraction -> { fraction } },
                )
                Spacer(Modifier.height(8.dp))
                AppText(status)
            }
        },
        primaryActions = {},
        secondaryActions = {
            ActionButton(
                variant = ActionVariant.Quiet,
                onClick = onCancel,
            ) {
                AppText(androidx.compose.ui.res.stringResource(android.R.string.cancel))
            }
        },
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    )
}
