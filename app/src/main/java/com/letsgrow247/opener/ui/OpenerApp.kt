package com.letsgrow247.opener.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.letsgrow247.opener.files.FileLoader
import com.letsgrow247.opener.files.FileTooLargeException
import com.letsgrow247.opener.files.OpenedFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Navigation is a simple stack of open files: the home screen when empty, otherwise the top file.
 * Opening a file inside a ZIP pushes it; Back pops it.
 */
@Composable
fun OpenerApp(incomingUri: MutableState<Uri?>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val stack = remember { mutableStateListOf<OpenedFile>() }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun open(uri: Uri) {
        scope.launch {
            loading = true
            error = null
            try {
                stack.add(FileLoader.load(context, uri))
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecurityException) {
                error = "OpenLite wasn't allowed to read this file. Go back to the app it came from and open it again."
            } catch (e: java.io.FileNotFoundException) {
                error = "This file no longer exists, or the app that sent it has closed it."
            } catch (e: FileTooLargeException) {
                error = e.message
            } catch (e: Throwable) {
                error = "Couldn't open this file."
            } finally {
                loading = false
            }
        }
    }

    // A file came in from "Open with" / "Share".
    LaunchedEffect(incomingUri.value) {
        incomingUri.value?.let {
            incomingUri.value = null
            stack.clear()
            open(it)
        }
    }

    // The system file picker: works without any storage permission.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(::open)
    }

    BackHandler(enabled = stack.isNotEmpty()) { stack.removeAt(stack.lastIndex) }

    if (stack.isEmpty()) {
        HomeScreen(
            loading = loading,
            error = error,
            onPickFile = { picker.launch(arrayOf("*/*")) },
        )
    } else {
        ViewerScreen(
            file = stack.last(),
            onBack = { stack.removeAt(stack.lastIndex) },
            onOpenChild = { stack.add(it) },
        )
    }
}
