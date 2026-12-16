package com.markitdown.mobile.ui

sealed interface MarkItDownUiState {

    data object Idle : MarkItDownUiState

    data class Converting(
        val fileName: String,
        val fileSizeLabel: String
    ) : MarkItDownUiState

    data class Success(
        val fileName: String,
        val markdown: String,
        val originalMarkdown: String,
        val elapsedMs: Long
    ) : MarkItDownUiState {
        val isEdited: Boolean
            get() = markdown != originalMarkdown
    }

    data class Error(
        val fileName: String?,
        val message: String,
        val technicalDetail: String? = null
    ) : MarkItDownUiState
}
