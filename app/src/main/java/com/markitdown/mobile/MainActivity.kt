package com.markitdown.mobile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.markitdown.mobile.ui.MarkItDownScreen
import com.markitdown.mobile.ui.MarkItDownViewModel
import com.markitdown.mobile.ui.theme.MarkItDownTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MarkItDownTheme {
                val vm: MarkItDownViewModel = viewModel()
                MarkItDownScreen(viewModel = vm)
            }
        }
    }
}
