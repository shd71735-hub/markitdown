package com.markitdown.mobile

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.markitdown.mobile.ui.MarkItDownScreen
import com.markitdown.mobile.ui.MarkItDownViewModel
import com.markitdown.mobile.ui.theme.MarkItDownTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MarkItDownViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }

        setContent {
            MarkItDownTheme {
                MarkItDownScreen(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action != Intent.ACTION_SEND) return

        val sharedUri = extractSharedUri(intent)
        if (sharedUri != null) {
            viewModel.convertUri(
                uri = sharedUri,
                sourceLabel = "Shared File"
            )
            // Clear action so configuration changes do not re-trigger conversion
            intent.action = null
        }
    }

    private fun extractSharedUri(intent: Intent): Uri? {
        val streamUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }

        if (streamUri != null) return streamUri

        val clipData = intent.clipData
        if (clipData != null && clipData.itemCount > 0) {
            return clipData.getItemAt(0).uri
        }

        return null
    }
}
