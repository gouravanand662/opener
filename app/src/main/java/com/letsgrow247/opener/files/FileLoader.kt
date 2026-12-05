package com.letsgrow247.opener.files

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit

/** A file we have copied into our private cache, ready to show. */
data class OpenedFile(
    val file: File,
    /** The name the user knows the file by (e.g. "Invoice March.pages"). */
    val name: String,
    /** MIME type the sending app told us, if any. Often wrong or missing — see [FileTypes]. */
    val mimeType: String?,
) {
    val size: Long get() = file.length()
    val extension: String get() = name.substringAfterLast('.', "").lowercase()
}

class FileTooLargeException(limitBytes: Long) :
    IOException("This file is bigger than ${limitBytes / (1024 * 1024)} MB, which OpenLite can't handle yet.")

object FileLoader {
    const val MAX_FILE_BYTES = 300L * 1024 * 1024
    private const val CACHE_DIR = "opened"

    /**
     * Copies the file behind [uri] into our cache.
     *
     * Why copy instead of reading the uri directly? The sender's permission can disappear when
     * their app closes, and PDF/ZIP readers need a real, seekable file — many uris are just streams.
     */
    suspend fun load(context: Context, uri: Uri): OpenedFile = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var name: String? = null
        var declaredSize = -1L
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { c ->
                    if (c.moveToFirst()) {
                        val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val si = c.getColumnIndex(OpenableColumns.SIZE)
                        if (ni >= 0 && !c.isNull(ni)) name = c.getString(ni)
                        if (si >= 0 && !c.isNull(si)) declaredSize = c.getLong(si)
                    }
                }
        }
        if (declaredSize > MAX_FILE_BYTES) throw FileTooLargeException(MAX_FILE_BYTES)

        val displayName = name?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')
            ?: "file"
        val dest = newCacheFile(context, displayName)
        val input = resolver.openInputStream(uri) ?: throw IOException("Couldn't read this file.")
        input.use { copyLimited(it, dest) }
        OpenedFile(dest, displayName, resolver.getType(uri))
    }

    /** A fresh file in its own folder, so it keeps its real name when shared onwards. */
    fun newCacheFile(context: Context, name: String): File {
        val safeName = name
            .replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]"), "_")
            .take(120)
            .ifBlank { "file" }
        val dir = File(File(context.cacheDir, CACHE_DIR), System.nanoTime().toString())
        dir.mkdirs()
        return File(dir, safeName)
    }

    /** Copies with a size cap, which also protects us from "zip bombs". */
    fun copyLimited(input: InputStream, dest: File, limit: Long = MAX_FILE_BYTES) {
        var total = 0L
        dest.outputStream().use { out ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                total += n
                if (total > limit) {
                    out.close()
                    dest.delete()
                    throw FileTooLargeException(limit)
                }
                out.write(buffer, 0, n)
            }
        }
    }

    /** Deletes copies older than a day so the cache never grows forever. */
    fun cleanOldCopies(context: Context) {
        val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1)
        File(context.cacheDir, CACHE_DIR).listFiles()?.forEach { dir ->
            if (dir.lastModified() < cutoff) dir.deleteRecursively()
        }
    }

    /** Reads at most [max] bytes from the start of a file. */
    fun readHead(file: File, max: Int): ByteArray {
        file.inputStream().use { input ->
            val buffer = ByteArray(minOf(max.toLong(), file.length()).toInt())
            var read = 0
            while (read < buffer.size) {
                val n = input.read(buffer, read, buffer.size - read)
                if (n < 0) break
                read += n
            }
            return if (read == buffer.size) buffer else buffer.copyOf(read)
        }
    }
}
