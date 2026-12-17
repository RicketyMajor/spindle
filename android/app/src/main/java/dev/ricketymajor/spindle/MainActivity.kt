package dev.ricketymajor.spindle

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.ricketymajor.spindle.ui.screens.LibraryScreen
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    // Re-checked on every resume: the user grants access in system settings and comes back.
    private var hasAccess by mutableStateOf(false)
    private var openNow by mutableIntStateOf(0) // bumped by the media notification
    private val container get() = (application as SpindleApp).container

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (intent?.getBooleanExtra(OPEN_NOW, false) == true) openNow++
        setContent {
            val catalog by container.catalog.collectAsState()
            val scan by container.scanner.state.collectAsState()
            val now by container.playback.now.collectAsState()
            LibraryScreen(hasAccess, container.root, catalog, scan, now, container.playback, ::requestAccess, onReindex = { container.scope.launch { container.scanner.scan(full = true) } }, openNow = openNow)
        }
        container.scope.launch { container.playback.restore() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(OPEN_NOW, false)) openNow++
    }

    override fun onResume() {
        super.onResume()
        hasAccess = Environment.isExternalStorageManager()
        if (hasAccess) container.scanner.scanIfStale(container.scope)
    }

    private fun requestAccess() {
        startActivity(
            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")),
        )
    }

    companion object {
        /** Set by the media notification: open sonando. */
        const val OPEN_NOW = "dev.ricketymajor.spindle.OPEN_NOW"
    }
}
