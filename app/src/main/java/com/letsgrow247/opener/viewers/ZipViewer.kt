package com.letsgrow247.opener.viewers

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import com.letsgrow247.opener.files.FileLoader
import com.letsgrow247.opener.files.OpenedFile
import com.letsgrow247.opener.ui.InfoBanner
import com.letsgrow247.opener.ui.Load
import com.letsgrow247.opener.ui.LoadingBox
import com.letsgrow247.opener.ui.MessageBox
import com.letsgrow247.opener.ui.formatSize
import com.letsgrow247.opener.ui.rememberLoad
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.charset.Charset
import java.util.zip.ZipFile

private const val MAX_LISTED_ENTRIES = 5000

/** [path] is the entry's exact name in the archive (needed to read it back). */
private class ZipEntryInfo(val path: String, val size: Long) {
    // Some Windows tools write folders as "a\b.txt" instead of the standard "a/b.txt".
    private val normalized = path.replace('\\', '/')
    val fileName get() = normalized.substringAfterLast('/')
    val folder get() = normalized.substringBeforeLast('/', "")
}

private class ZipListing(val entries: List<ZipEntryInfo>, val charset: Charset, val truncated: Boolean)

@Composable
fun ZipViewer(file: OpenedFile, onOpenChild: (OpenedFile) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var extracting by remember { mutableStateOf(false) }
    var extractError by remember { mutableStateOf<String?>(null) }

    when (val listing = rememberLoad(file) { listZip(file.file) }) {
        Load.Loading -> LoadingBox()
        is Load.Failed -> MessageBox("Can't open this archive", listing.message)
        is Load.Ready -> {
            val zip = listing.value
            if (zip.entries.isEmpty()) {
                MessageBox("Empty archive", "There are no files inside.")
                return
            }
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize()) {
                    InfoBanner(
                        "${zip.entries.size}${if (zip.truncated) "+" else ""} files inside. Tap one to open it." +
                            (extractError?.let { "\n⚠ $it" } ?: "")
                    )
                    LazyColumn(Modifier.fillMaxSize()) {
                        items(zip.entries) { entry ->
                            ListItem(
                                headlineContent = { Text(entry.fileName, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                                supportingContent = {
                                    Text(
                                        listOf(entry.folder, formatSize(entry.size)).filter { it.isNotEmpty() }.joinToString("  ·  "),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                modifier = Modifier.clickable(enabled = !extracting) {
                                    scope.launch {
                                        extracting = true
                                        extractError = null
                                        try {
                                            onOpenChild(extract(context, file.file, zip.charset, entry))
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (e: Throwable) {
                                            extractError = e.message ?: "Couldn't extract that file."
                                        } finally {
                                            extracting = false
                                        }
                                    }
                                },
                            )
                            HorizontalDivider()
                        }
                    }
                }
                if (extracting) CircularProgressIndicator(Modifier.align(Alignment.Center))
            }
        }
    }
}

/** ZIPs made on older Windows PCs store names in a legacy encoding, not UTF-8 — retry with that. */
private suspend fun listZip(file: File): ZipListing = withContext(Dispatchers.IO) {
    try {
        readListing(file, Charsets.UTF_8)
    } catch (e: Exception) {
        try {
            readListing(file, Charsets.ISO_8859_1)
        } catch (e2: Exception) {
            throw IOException("This archive is password-protected or damaged.")
        }
    }
}

private fun readListing(file: File, charset: Charset): ZipListing =
    ZipFile(file, ZipFile.OPEN_READ, charset).use { zip ->
        val all = zip.entries().asSequence()
            .filter { !it.isDirectory }
            // Hide macOS junk that confuses people.
            .filterNot { it.name.startsWith("__MACOSX/") || it.name.endsWith(".DS_Store") || it.name.endsWith("\\") }
            .map { ZipEntryInfo(it.name, it.size.coerceAtLeast(0)) }
            .take(MAX_LISTED_ENTRIES + 1)
            .toList()
        ZipListing(
            entries = all.take(MAX_LISTED_ENTRIES).sortedBy { it.path.lowercase() },
            charset = charset,
            truncated = all.size > MAX_LISTED_ENTRIES,
        )
    }

/**
 * Extracts one entry. We only keep the entry's *file name* — never its folder path — so a
 * malicious "../../something" entry can't write outside our cache ("zip slip").
 */
private suspend fun extract(context: Context, zipFile: File, charset: Charset, entry: ZipEntryInfo): OpenedFile =
    withContext(Dispatchers.IO) {
        ZipFile(zipFile, ZipFile.OPEN_READ, charset).use { zip ->
            val zipEntry = zip.getEntry(entry.path) ?: throw IOException("That file is missing from the archive.")
            val dest = FileLoader.newCacheFile(context, entry.fileName)
            zip.getInputStream(zipEntry).use { FileLoader.copyLimited(it, dest) }
            OpenedFile(dest, entry.fileName, mimeType = null)
        }
    }

/** Used by the iWork viewer: pulls a named entry out of a ZIP, or returns null. */
internal suspend fun extractFirstMatching(context: Context, zipFile: File, candidates: List<String>): OpenedFile? =
    withContext(Dispatchers.IO) {
        ZipFile(zipFile).use { zip ->
            val names = zip.entries().asSequence().map { it.name }.toList()
            val match = candidates.firstNotNullOfOrNull { c -> names.firstOrNull { it.equals(c, ignoreCase = true) } }
                ?: return@withContext null
            val dest = FileLoader.newCacheFile(context, match.substringAfterLast('/'))
            zip.getInputStream(zip.getEntry(match)).use { FileLoader.copyLimited(it, dest) }
            OpenedFile(dest, dest.name, mimeType = null)
        }
    }
