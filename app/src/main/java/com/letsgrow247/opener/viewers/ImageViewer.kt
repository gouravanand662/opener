package com.letsgrow247.opener.viewers

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import com.letsgrow247.opener.ui.Load
import com.letsgrow247.opener.ui.LoadingBox
import com.letsgrow247.opener.ui.MessageBox
import com.letsgrow247.opener.ui.rememberLoad
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Largest side we decode to. A 48 MP photo at full size would use ~190 MB of memory. */
private const val MAX_IMAGE_SIDE = 4096

@Composable
fun ImageViewer(file: File) {
    when (val image = rememberLoad(file) { decodeImage(file) }) {
        Load.Loading -> LoadingBox()
        is Load.Failed -> MessageBox("Can't show this image", image.message)
        is Load.Ready -> ZoomableImage(image.value)
    }
}

/**
 * Android 9+ (ImageDecoder) reads JPEG, PNG, GIF, WebP, BMP and HEIC, and applies the photo's
 * rotation. Android 12+ adds AVIF. No image library needed.
 */
private suspend fun decodeImage(file: File): Bitmap = withContext(Dispatchers.IO) {
    try {
        if (Build.VERSION.SDK_INT >= 28) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                val w = info.size.width
                val h = info.size.height
                val scale = minOf(1f, MAX_IMAGE_SIDE.toFloat() / maxOf(w, h))
                if (scale < 1f) {
                    decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
                }
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_IMAGE_SIDE) sample *= 2
            BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: throw IOException("unsupported")
        }
    } catch (e: OutOfMemoryError) {
        throw e
    } catch (e: Exception) {
        throw IOException(
            if (Build.VERSION.SDK_INT < 28) "This image format needs Android 9 or newer."
            else "This image is damaged or in a format your phone can't decode."
        )
    }
}

/** Pinch to zoom, drag to pan, double-tap to zoom in/out. */
@Composable
private fun ZoomableImage(bitmap: Bitmap) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val state = rememberTransformableState { zoomChange, panChange, _ ->
        scale = (scale * zoomChange).coerceIn(1f, 8f)
        offset = if (scale == 1f) Offset.Zero else offset + panChange
    }
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }

    Image(
        bitmap = imageBitmap,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    if (scale > 1f) { scale = 1f; offset = Offset.Zero } else scale = 2.5f
                })
            }
            .transformable(state)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
    )
}
