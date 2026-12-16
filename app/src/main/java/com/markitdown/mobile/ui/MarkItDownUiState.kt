package com.markitdown.mobile.ui

object MarkdownMetrics {
    fun charCount(text: String): Int = text.length

    fun wordCount(text: String): Int {
        if (text.isBlank()) return 0
        return text.trim().split(Regex("\\s+")).size
    }

    /**
     * Standard ~4 characters/token heuristic used for LLM context estimation.
     */
    fun estimatedTokens(text: String): Int {
        if (text.isBlank()) return 0
        return ((text.length + 3) / 4).coerceAtLeast(1)
    }
}

data class ConversionHistoryItem(
    val id: String,
    val fileName: String,
    val markdown: String,
    val originalMarkdown: String,
    val elapsedMs: Long,
    val sourceLabel: String,
    val convertedAtMillis: Long
) {
    val charCount: Int
        get() = MarkdownMetrics.charCount(markdown)

    val wordCount: Int
        get() = MarkdownMetrics.wordCount(markdown)

    val estimatedTokens: Int
        get() = MarkdownMetrics.estimatedTokens(markdown)
}

sealed interface MarkItDownUiState {

    data object Idle : MarkItDownUiState

    data class Converting(
        val fileName: String,
        val fileSizeLabel: String,
        val sourceLabel: String = "File Picker"
    ) : MarkItDownUiState

    data class Success(
        val historyId: String,
        val fileName: String,
        val markdown: String,
        val originalMarkdown: String,
        val elapsedMs: Long,
        val sourceLabel: String = "File Picker"
    ) : MarkItDownUiState {
        val isEdited: Boolean
            get() = markdown != originalMarkdown

        val charCount: Int
            get() = MarkdownMetrics.charCount(markdown)

        val wordCount: Int
            get() = MarkdownMetrics.wordCount(markdown)

        val estimatedTokens: Int
            get() = MarkdownMetrics.estimatedTokens(markdown)
    }

    data class Error(
        val fileName: String?,
        val message: String,
        val technicalDetail: String? = null
    ) : MarkItDownUiState
}
