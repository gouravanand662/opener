package com.opener.app.viewers

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.opener.app.files.FileHandoff
import com.opener.app.files.FileTypes
import com.opener.app.files.OpenedFile
import com.opener.app.ui.InfoBanner
import com.opener.app.ui.Load
import com.opener.app.ui.LoadingBox
import com.opener.app.ui.MessageBox
import com.opener.app.ui.rememberLoad

/**
 * Apple Pages / Numbers / Keynote files are ZIP archives. Apple saves a ready-made preview inside
 * them, so we can show it without understanding Apple's (undocumented) format at all.
 * Newer files keep a JPEG of the first page; files from iWork '09 keep a full PDF.
 */
private val previewCandidates = listOf(
    "QuickLook/Preview.pdf",   // iWork '09: the whole document
    "preview.jpg",             // iWork 2013+: first page, full size
    "preview-web.jpg",
    "QuickLook/Thumbnail.jpg",
    "preview-micro.jpg",
)

@Composable
fun IWorkViewer(file: OpenedFile) {
    val context = LocalContext.current
    val appName = FileTypes.iworkAppName(file.extension)

    when (val preview = rememberLoad(file) { extractFirstMatching(context, file.file, previewCandidates) }) {
        Load.Loading -> LoadingBox()
        is Load.Failed -> MessageBox("Can't open this file", preview.message)
        is Load.Ready -> {
            val p = preview.value
            if (p == null) {
                MessageBox(
                    "No preview inside",
                    "This $appName file was saved without a preview, so Opener can't show it yet.",
                    actionLabel = "Open in another app",
                    onAction = { FileHandoff.openInAnotherApp(context, file) },
                )
            } else {
                val isPdf = p.name.endsWith(".pdf", ignoreCase = true)
                Column(Modifier.fillMaxSize()) {
                    InfoBanner(
                        if (isPdf) "$appName document — showing the preview saved inside the file."
                        else "$appName document — showing the first-page preview saved inside the file."
                    )
                    Box(Modifier.weight(1f)) {
                        if (isPdf) PdfViewer(p.file) else ImageViewer(p.file)
                    }
                }
            }
        }
    }
}
