package com.letsgrow247.opener.files

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import com.letsgrow247.opener.MainActivity

/** Passing our cached copy on to other apps. */
object FileHandoff {

    fun openInAnotherApp(context: Context, f: OpenedFile) {
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uriFor(context, f), mimeFor(f))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        launchChooser(context, intent, "Open with")
    }

    fun share(context: Context, f: OpenedFile) {
        val intent = Intent(Intent.ACTION_SEND)
            .setType(mimeFor(f))
            .putExtra(Intent.EXTRA_STREAM, uriFor(context, f))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        launchChooser(context, intent, "Share")
    }

    private fun launchChooser(context: Context, intent: Intent, title: String) {
        val chooser = Intent.createChooser(intent, title)
            // Don't offer OpenLite itself — that would just loop back here.
            .putExtra(
                Intent.EXTRA_EXCLUDE_COMPONENTS,
                arrayOf(ComponentName(context, MainActivity::class.java)),
            )
        try {
            context.startActivity(chooser)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, "No other app can open this file.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun uriFor(context: Context, f: OpenedFile) =
        FileProvider.getUriForFile(context, "${context.packageName}.files", f.file)

    private fun mimeFor(f: OpenedFile): String =
        f.mimeType?.takeIf { it != "application/octet-stream" }
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension)
            ?: "*/*"
}
