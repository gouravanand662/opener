package com.letsgrow247.opener.viewers

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.letsgrow247.opener.ui.Load
import com.letsgrow247.opener.ui.LoadingBox
import com.letsgrow247.opener.ui.MessageBox
import com.letsgrow247.opener.ui.rememberLoad
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Widest bitmap we'll render per page. Caps memory use (~23 MB per page) on cheap phones. */
private const val MAX_RENDER_WIDTH = 2048
private const val MAX_ZOOM = 3f

/**
 * Wraps Android's built-in PdfRenderer (0 KB added to the app).
 * PdfRenderer can only draw one page at a time, so every call goes through a [Mutex].
 */
private class PdfDocument(file: File) : AutoCloseable {
    private val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer: PdfRenderer = try {
        PdfRenderer(fd)
    } catch (e: SecurityException) {
        fd.close()
        throw IOException("This PDF is password-protected. OpenLite can't open protected PDFs yet.")
    } catch (e: Throwable) {
        fd.close()
        throw IOException("This PDF looks damaged and can't be opened.")
    }
    private val lock = Mutex()
    private var closed = false
    val pageCount: Int = renderer.pageCount

    suspend fun render(index: Int, widthPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        lock.withLock {
            if (closed) return@withLock null
            renderer.openPage(index).use { page ->
                val w = widthPx.coerceIn(1, MAX_RENDER_WIDTH)
                val h = (page.height.toLong() * w / page.width.coerceAtLeast(1)).toInt().coerceAtLeast(1)
                Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
                    bmp.eraseColor(Color.WHITE) // PDFs assume white paper
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            }
        }
    }

    /** Waits for any page still drawing, then releases the file. */
    override fun close() {
        CoroutineScope(Dispatchers.IO).launch {
            lock.withLock {
                if (!closed) {
                    closed = true
                    renderer.close()
                    fd.close()
                }
            }
        }
    }
}

@Composable
fun PdfViewer(file: File) {
    when (val doc = rememberLoad(file) { withContext(Dispatchers.IO) { PdfDocument(file) } }) {
        Load.Loading -> LoadingBox()
        is Load.Failed -> MessageBox("Can't open this PDF", doc.message)
        is Load.Ready -> {
            DisposableEffect(doc.value) { onDispose { doc.value.close() } }
            if (doc.value.pageCount == 0) MessageBox("Empty PDF", "This PDF has no pages.")
            else PdfPages(doc.value)
        }
    }
}

@Composable
private fun PdfPages(doc: PdfDocument) {
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    val listState = rememberLazyListState()

    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant)) {
        val pageWidth = maxWidth * zoom
        val pageWidthPx = with(LocalDensity.current) { pageWidth.roundToPx() }

        // Zoom = make pages wider and let the user scroll sideways. Simple and never fights scrolling.
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxHeight().horizontalScroll(rememberScrollState()).width(pageWidth),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(doc.pageCount) { index ->
                PdfPage(doc, index, pageWidthPx, Modifier.width(pageWidth))
            }
        }

        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.8f),
            modifier = Modifier.align(Alignment.BottomStart).padding(16.dp),
        ) {
            Text(
                "${listState.firstVisibleItemIndex + 1} / ${doc.pageCount}",
                color = MaterialTheme.colorScheme.inverseOnSurface,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }

        Row(Modifier.align(Alignment.BottomEnd).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallFloatingActionButton(onClick = { zoom = (zoom - 0.5f).coerceAtLeast(1f) }) { Text("−") }
            SmallFloatingActionButton(onClick = { zoom = (zoom + 0.5f).coerceAtMost(MAX_ZOOM) }) { Text("+") }
        }
    }
}

@Composable
private fun PdfPage(doc: PdfDocument, index: Int, widthPx: Int, modifier: Modifier) {
    val renderWidth = widthPx.coerceAtMost(MAX_RENDER_WIDTH)
    // Keeps showing the previous bitmap while a sharper one renders after zooming.
    val bitmap by produceState<Bitmap?>(null, doc, index, renderWidth) {
        value = try {
            doc.render(index, renderWidth)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            null // one broken page shouldn't break the whole document
        }
    }
    val b = bitmap
    if (b == null) {
        Box(modifier.aspectRatio(1f / 1.414f).background(androidx.compose.ui.graphics.Color.White))
    } else {
        Image(
            bitmap = b.asImageBitmap(),
            contentDescription = "Page ${index + 1}",
            contentScale = ContentScale.FillWidth,
            modifier = modifier.aspectRatio(b.width.toFloat() / b.height),
        )
    }
}
