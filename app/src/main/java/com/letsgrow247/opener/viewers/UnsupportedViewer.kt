package com.letsgrow247.opener.viewers

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.letsgrow247.opener.files.FileHandoff
import com.letsgrow247.opener.files.FileKind
import com.letsgrow247.opener.files.OpenedFile
import com.letsgrow247.opener.ui.MessageBox
import com.letsgrow247.opener.ui.formatSize

/** Never a dead end: explain what the file is and offer the next best step. */
@Composable
fun UnsupportedViewer(file: OpenedFile, kind: FileKind) {
    val context = LocalContext.current
    val type = file.extension.uppercase().ifEmpty { "Unknown" }
    val message = if (kind == FileKind.OFFICE) {
        "OpenLite doesn't show $type files yet. Apps like Google Docs, Sheets or Slides can open it."
    } else {
        "OpenLite doesn't recognise this kind of file yet."
    }
    MessageBox(
        title = "$type file · ${formatSize(file.size)}",
        message = message,
        actionLabel = "Open in another app",
        onAction = { FileHandoff.openInAnotherApp(context, file) },
    )
}
