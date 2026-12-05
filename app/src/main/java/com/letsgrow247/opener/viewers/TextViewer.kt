package com.letsgrow247.opener.viewers

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.letsgrow247.opener.files.FileLoader
import com.letsgrow247.opener.ui.InfoBanner
import com.letsgrow247.opener.ui.Load
import com.letsgrow247.opener.ui.LoadingBox
import com.letsgrow247.opener.ui.MessageBox
import com.letsgrow247.opener.ui.rememberLoad
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

private const val MAX_TEXT_BYTES = 2 * 1024 * 1024
private const val MAX_LINE_CHARS = 2000

private class TextPreview(val lines: List<String>, val truncated: Boolean)

@Composable
fun TextViewer(file: File, prettyJson: Boolean) {
    when (val text = rememberLoad(file, prettyJson) { readPreview(file, prettyJson) }) {
        Load.Loading -> LoadingBox()
        is Load.Failed -> MessageBox("Can't read this file", text.message)
        is Load.Ready -> Column(Modifier.fillMaxSize()) {
            if (text.value.truncated) InfoBanner("Large file — showing the first 2 MB.")
            SelectionContainer {
                // LazyColumn only draws visible lines, so even huge logs scroll smoothly.
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp)) {
                    items(text.value.lines) { line ->
                        Text(line, fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 18.sp)
                    }
                }
            }
        }
    }
}

private suspend fun readPreview(file: File, prettyJson: Boolean): TextPreview = withContext(Dispatchers.IO) {
    val truncated = file.length() > MAX_TEXT_BYTES
    var text = decodeText(FileLoader.readHead(file, MAX_TEXT_BYTES))
    if (prettyJson && !truncated) text = prettyPrintJson(text) ?: text
    val lines = text.lines().flatMap { if (it.length > MAX_LINE_CHARS) it.chunked(MAX_LINE_CHARS) else listOf(it) }
    TextPreview(lines, truncated)
}

/** Handles the byte-order marks Windows tools add; everything else is read as UTF-8. */
internal fun decodeText(bytes: ByteArray): String {
    fun b(i: Int) = if (i < bytes.size) bytes[i].toInt() and 0xFF else -1
    return when {
        b(0) == 0xEF && b(1) == 0xBB && b(2) == 0xBF -> String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        b(0) == 0xFF && b(1) == 0xFE -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        b(0) == 0xFE && b(1) == 0xFF -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        else -> String(bytes, Charsets.UTF_8)
    }
}

private fun prettyPrintJson(text: String): String? = runCatching {
    val t = text.trim()
    when {
        t.startsWith("{") -> JSONObject(t).toString(2)
        t.startsWith("[") -> JSONArray(t).toString(2)
        else -> null
    }?.replace("\\/", "/")
}.getOrNull()
