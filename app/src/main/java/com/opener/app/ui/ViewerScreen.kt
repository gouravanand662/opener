package com.opener.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import com.opener.app.files.FileHandoff
import com.opener.app.files.FileKind
import com.opener.app.files.FileTypes
import com.opener.app.files.OpenedFile
import com.opener.app.viewers.CsvViewer
import com.opener.app.viewers.ImageViewer
import com.opener.app.viewers.IWorkViewer
import com.opener.app.viewers.PdfViewer
import com.opener.app.viewers.TextViewer
import com.opener.app.viewers.UnsupportedViewer
import com.opener.app.viewers.ZipViewer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerScreen(file: OpenedFile, onBack: () -> Unit, onOpenChild: (OpenedFile) -> Unit) {
    val context = LocalContext.current
    val kind = remember(file) { FileTypes.detect(file) }
    var menuOpen by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(file.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "More options")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Share") },
                            onClick = { menuOpen = false; FileHandoff.share(context, file) },
                        )
                        DropdownMenuItem(
                            text = { Text("Open in another app") },
                            onClick = { menuOpen = false; FileHandoff.openInAnotherApp(context, file) },
                        )
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (kind) {
                FileKind.PDF -> PdfViewer(file.file)
                FileKind.IMAGE -> ImageViewer(file.file)
                FileKind.TEXT -> TextViewer(file.file, prettyJson = false)
                FileKind.JSON -> TextViewer(file.file, prettyJson = true)
                FileKind.CSV -> CsvViewer(file)
                FileKind.ZIP -> ZipViewer(file, onOpenChild)
                FileKind.IWORK -> IWorkViewer(file)
                FileKind.OFFICE, FileKind.UNKNOWN -> UnsupportedViewer(file, kind)
            }
        }
    }
}
