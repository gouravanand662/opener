package com.letsgrow247.opener.viewers

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.letsgrow247.opener.files.FileLoader
import com.letsgrow247.opener.files.OpenedFile
import com.letsgrow247.opener.ui.InfoBanner
import com.letsgrow247.opener.ui.Load
import com.letsgrow247.opener.ui.LoadingBox
import com.letsgrow247.opener.ui.MessageBox
import com.letsgrow247.opener.ui.rememberLoad
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_CSV_BYTES = 5 * 1024 * 1024
private const val MAX_ROWS = 10_000
private const val MAX_COLUMNS = 60
private val CELL_WIDTH = 140.dp

private class Table(val rows: List<List<String>>, val columns: Int, val truncated: Boolean)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CsvViewer(file: OpenedFile) {
    when (val table = rememberLoad(file) { readTable(file) }) {
        Load.Loading -> LoadingBox()
        is Load.Failed -> MessageBox("Can't read this table", table.message)
        is Load.Ready -> {
            val t = table.value
            if (t.rows.isEmpty()) {
                MessageBox("Empty file", "This file has no rows.")
                return
            }
            Column(Modifier.fillMaxSize()) {
                if (t.truncated) InfoBanner("Large file — showing the first ${t.rows.size} rows.")
                LazyColumn(
                    Modifier.fillMaxHeight().horizontalScroll(rememberScrollState()).width(CELL_WIDTH * t.columns),
                ) {
                    // First row is usually the header: keep it pinned while scrolling.
                    stickyHeader { TableRow(t.rows.first(), t.columns, header = true) }
                    itemsIndexed(t.rows.drop(1)) { _, row -> TableRow(row, t.columns, header = false) }
                }
            }
        }
    }
}

@Composable
private fun TableRow(cells: List<String>, columns: Int, header: Boolean) {
    val bg = if (header) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface
    Row(Modifier.background(bg)) {
        for (i in 0 until columns) {
            Text(
                cells.getOrElse(i) { "" },
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                fontWeight = if (header) FontWeight.SemiBold else FontWeight.Normal,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .width(CELL_WIDTH)
                    .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
    }
}

private suspend fun readTable(file: OpenedFile): Table = withContext(Dispatchers.IO) {
    val text = decodeText(FileLoader.readHead(file.file, MAX_CSV_BYTES))
    val delimiter = if (file.extension == "tsv") '\t' else guessDelimiter(text)
    val rows = parseCsv(text, delimiter, MAX_ROWS)
    val columns = rows.maxOfOrNull { it.size }?.coerceAtMost(MAX_COLUMNS) ?: 0
    Table(rows, columns, truncated = rows.size >= MAX_ROWS || file.size > MAX_CSV_BYTES)
}

/** Excel in many countries saves CSV with ';' instead of ','. Pick whichever the header uses most. */
private fun guessDelimiter(text: String): Char {
    val firstLine = text.lineSequence().firstOrNull().orEmpty()
    return listOf(',', ';', '\t', '|').maxBy { c -> firstLine.count { it == c } }
}

/** A small CSV parser that understands "quoted, fields", "" escapes and line breaks inside quotes. */
internal fun parseCsv(text: String, delimiter: Char, maxRows: Int): List<List<String>> {
    val rows = ArrayList<List<String>>()
    var row = ArrayList<String>()
    val cell = StringBuilder()
    var inQuotes = false
    var i = 0
    while (i < text.length && rows.size < maxRows) {
        val c = text[i]
        if (inQuotes) {
            if (c == '"') {
                if (i + 1 < text.length && text[i + 1] == '"') { cell.append('"'); i++ } else inQuotes = false
            } else cell.append(c)
        } else when (c) {
            '"' -> inQuotes = true
            delimiter -> { row.add(cell.toString()); cell.clear() }
            '\r' -> {}
            '\n' -> { row.add(cell.toString()); cell.clear(); rows.add(row); row = ArrayList() }
            else -> cell.append(c)
        }
        i++
    }
    if ((cell.isNotEmpty() || row.isNotEmpty()) && rows.size < maxRows) {
        row.add(cell.toString())
        rows.add(row)
    }
    return rows
}
