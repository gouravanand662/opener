package com.opener.app.viewers

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.opener.app.files.FileHandoff
import com.opener.app.files.FileKind
import com.opener.app.files.OpenedFile
import com.opener.app.ui.MessageBox
import com.opener.app.ui.formatSize

/** Never a dead end: explain what the file is and offer the next best step. */
@Composable
fun UnsupportedViewer(file: OpenedFile, kind: FileKind) {
    val context = LocalContext.current
    val type = file.extension.uppercase().ifEmpty { "Unknown" }
    val message = if (kind == FileKind.OFFICE) {
        "Opener doesn't show $type files yet. Apps like Google Docs, Sheets or Slides can open it."
    } else {
        "Opener doesn't recognise this kind of file yet."
    }
    MessageBox(
        title = "$type file · ${formatSize(file.size)}",
        message = message,
        actionLabel = "Open in another app",
        onAction = { FileHandoff.openInAnotherApp(context, file) },
    )
}
