package com.letsgrow247.opener

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.IntentCompat
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.lifecycleScope
import com.letsgrow247.opener.files.FileLoader
import com.letsgrow247.opener.ui.OpenerApp
import com.letsgrow247.opener.ui.OpenerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    /** A file another app asked us to open. The UI picks it up and clears it. */
    private val incomingUri = mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge() // required look for apps targeting Android 15+
        super.onCreate(savedInstanceState)

        lifecycleScope.launch(Dispatchers.IO) { FileLoader.cleanOldCopies(this@MainActivity) }
        if (savedInstanceState == null) incomingUri.value = intent.fileUri()

        setContent {
            OpenerTheme { OpenerApp(incomingUri) }
        }
    }

    // If OpenLite is already open and the user taps another file, Android delivers it here.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.fileUri()?.let { incomingUri.value = it }
    }

    private fun Intent.fileUri(): Uri? = when (action) {
        Intent.ACTION_VIEW -> data
        Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(this, Intent.EXTRA_STREAM, Uri::class.java)
        else -> null
    }
}
