package com.example

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.MainScreen
import com.example.ui.ScanProViewModel
import com.example.ui.theme.ScanProTheme

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val viewModel: ScanProViewModel = viewModel()
            val themeMode by viewModel.themeMode.collectAsState()

            ScanProTheme(themeMode = themeMode) {
                MainScreen(viewModel = viewModel)
            }
        }
        if (savedInstanceState == null) handleIncomingIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    /** "Open with ScanPro" (VIEW) aur "Share to ScanPro" (SEND / SEND_MULTIPLE) handle karta hai. */
    private fun handleIncomingIntent(i: Intent?) {
        if (i == null) return
        val uris: List<Uri> = when (i.action) {
            Intent.ACTION_VIEW -> listOfNotNull(i.data)
            Intent.ACTION_SEND -> listOfNotNull(
                if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else @Suppress("DEPRECATION") i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            )
            Intent.ACTION_SEND_MULTIPLE ->
                (if (Build.VERSION.SDK_INT >= 33) i.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else @Suppress("DEPRECATION") i.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM))
                    ?: emptyList<Uri>()
            else -> emptyList()
        }
        // Security: reject file:// URIs that point into this app's private storage
        val safeUris = uris.filter { uri ->
            uri.scheme != "file" || runCatching {
                !java.io.File(uri.path!!).canonicalPath.startsWith(java.io.File(applicationInfo.dataDir).canonicalPath + "/")
            }.getOrDefault(false)
        }
        if (safeUris.isNotEmpty()) {
            ViewModelProvider(this)[ScanProViewModel::class.java].postIncomingUris(safeUris)
            // Dobara process na ho (rotation/recreate par)
            i.action = null
        }
    }
}
