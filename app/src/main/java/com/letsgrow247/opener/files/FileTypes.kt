package com.letsgrow247.opener.files

enum class FileKind { PDF, IMAGE, TEXT, JSON, CSV, ZIP, IWORK, OFFICE, UNKNOWN }

/**
 * Works out what a file really is.
 *
 * We trust, in order: the file's first bytes ("magic numbers"), then its extension, then the
 * MIME type the sender gave. Senders very often say "application/octet-stream" (= "no idea"),
 * which is exactly the kind of file people struggle to open.
 */
object FileTypes {
    private val imageExt = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif", "ico")
    private val iworkExt = setOf("pages", "numbers", "key")
    private val officeExt = setOf("doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "rtf", "epub")
    private val textExt = setOf(
        "txt", "md", "markdown", "log", "xml", "html", "htm", "yaml", "yml", "ini", "cfg", "conf",
        "properties", "toml", "vcf", "ics", "srt", "vtt", "sql", "sh", "bat", "ps1", "py", "js", "ts",
        "kt", "java", "c", "cpp", "h", "cs", "go", "rs", "swift", "php", "rb", "css", "gradle", "env",
    )

    fun detect(f: OpenedFile): FileKind {
        val ext = f.extension
        val mime = f.mimeType?.lowercase().orEmpty()
        val head = runCatching { FileLoader.readHead(f.file, 16) }.getOrDefault(ByteArray(0))
        val zip = isZip(head)

        return when {
            zip && (ext in iworkExt || mime.contains("iwork") || mime.startsWith("application/vnd.apple.")) -> FileKind.IWORK
            head.startsWithAscii("%PDF") || ext == "pdf" || mime == "application/pdf" -> FileKind.PDF
            isImage(head) || ext in imageExt || mime.startsWith("image/") -> FileKind.IMAGE
            ext in officeExt -> FileKind.OFFICE
            zip || ext == "zip" || mime.contains("zip") -> FileKind.ZIP
            ext == "json" || mime == "application/json" -> FileKind.JSON
            ext == "csv" || ext == "tsv" || mime == "text/csv" || mime == "text/tab-separated-values" -> FileKind.CSV
            ext in textExt || mime.startsWith("text/") || looksLikeText(f) -> FileKind.TEXT
            else -> FileKind.UNKNOWN
        }
    }

    fun iworkAppName(ext: String) = when (ext) {
        "pages" -> "Apple Pages"
        "numbers" -> "Apple Numbers"
        "key" -> "Apple Keynote"
        else -> "Apple iWork"
    }

    private fun isZip(h: ByteArray) =
        h.size >= 4 && h[0] == 0x50.toByte() && h[1] == 0x4B.toByte() && h[2] == 0x03.toByte() && h[3] == 0x04.toByte()

    private fun isImage(h: ByteArray): Boolean {
        if (h.size >= 3 && h[0] == 0xFF.toByte() && h[1] == 0xD8.toByte() && h[2] == 0xFF.toByte()) return true // JPEG
        if (h.size >= 4 && h[0] == 0x89.toByte() && h.startsWithAscii("PNG", offset = 1)) return true
        if (h.startsWithAscii("GIF8")) return true
        if (h.startsWithAscii("RIFF") && h.startsWithAscii("WEBP", offset = 8)) return true
        if (h.startsWithAscii("ftyp", offset = 4)) { // HEIC / HEIF / AVIF all use this ISO container
            val brand = String(h, 8, minOf(4, h.size - 8).coerceAtLeast(0), Charsets.US_ASCII)
            return brand in setOf("heic", "heix", "hevc", "heim", "heis", "mif1", "msf1", "avif")
        }
        return false
    }

    /** Text files have no zero bytes and almost no control characters. */
    private fun looksLikeText(f: OpenedFile): Boolean {
        val sample = runCatching { FileLoader.readHead(f.file, 8 * 1024) }.getOrNull() ?: return false
        if (sample.isEmpty()) return true
        var control = 0
        for (b in sample) {
            val c = b.toInt() and 0xFF
            if (c == 0) return false
            if (c < 0x20 && c != 0x09 && c != 0x0A && c != 0x0D && c != 0x0C) control++
        }
        return control * 50 < sample.size // under 2%
    }

    private fun ByteArray.startsWithAscii(s: String, offset: Int = 0): Boolean {
        if (size < offset + s.length) return false
        return s.indices.all { this[offset + it] == s[it].code.toByte() }
    }
}
