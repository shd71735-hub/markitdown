package com.markitdown.mobile.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.markitdown.mobile.data.ConversionResult
import com.markitdown.mobile.data.FileCacheHelper
import com.markitdown.mobile.data.MarkItDownRepository
import com.markitdown.mobile.data.StagedDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class MarkItDownViewModel(
    application: Application
) : AndroidViewModel(application) {

    companion object {
        private const val MAX_HISTORY_ITEMS = 20
    }

    private val repository = MarkItDownRepository()

    private val _uiState = MutableStateFlow<MarkItDownUiState>(MarkItDownUiState.Idle)
    val uiState: StateFlow<MarkItDownUiState> = _uiState.asStateFlow()

    private val _history = MutableStateFlow<List<ConversionHistoryItem>>(emptyList())
    val history: StateFlow<List<ConversionHistoryItem>> = _history.asStateFlow()

    private var conversionJob: Job? = null

    init {
        viewModelScope.launch(Dispatchers.IO) {
            FileCacheHelper.clearStaleCache(getApplication())
        }
    }

    fun convertUri(uri: Uri, sourceLabel: String = "File Picker") {
        conversionJob?.cancel()
        conversionJob = viewModelScope.launch {
            _uiState.value = MarkItDownUiState.Converting(
                fileName = "Reading document…",
                fileSizeLabel = "",
                sourceLabel = sourceLabel
            )

            var staged: StagedDocument? = null
            try {
                staged = withContext(Dispatchers.IO) {
                    FileCacheHelper.stageUriToCache(getApplication(), uri)
                }

                _uiState.value = MarkItDownUiState.Converting(
                    fileName = staged.displayName,
                    fileSizeLabel = FileCacheHelper.formatFileSize(staged.sizeBytes),
                    sourceLabel = sourceLabel
                )

                when (val result = repository.convertDocument(staged)) {
                    is ConversionResult.Success -> {
                        val historyItem = ConversionHistoryItem(
                            id = UUID.randomUUID().toString(),
                            fileName = staged.displayName,
                            markdown = result.markdown,
                            originalMarkdown = result.markdown,
                            elapsedMs = result.elapsedMs,
                            sourceLabel = sourceLabel,
                            convertedAtMillis = System.currentTimeMillis()
                        )

                        _history.update { currentList ->
                            (listOf(historyItem) + currentList).take(MAX_HISTORY_ITEMS)
                        }

                        _uiState.value = MarkItDownUiState.Success(
                            historyId = historyItem.id,
                            fileName = historyItem.fileName,
                            markdown = historyItem.markdown,
                            originalMarkdown = historyItem.originalMarkdown,
                            elapsedMs = historyItem.elapsedMs,
                            sourceLabel = historyItem.sourceLabel
                        )
                    }
                    is ConversionResult.Failure -> {
                        _uiState.value = MarkItDownUiState.Error(
                            fileName = staged.displayName,
                            message = result.userMessage,
                            technicalDetail = result.technicalDetail
                        )
                    }
                }
            } catch (exc: Exception) {
                _uiState.value = MarkItDownUiState.Error(
                    fileName = staged?.displayName,
                    message = exc.message ?: "Could not open the selected file.",
                    technicalDetail = exc.stackTraceToString()
                )
            } finally {
                val fileToDelete = staged?.file
                if (fileToDelete != null) {
                    withContext(Dispatchers.IO) {
                        FileCacheHelper.deleteStagedFile(fileToDelete)
                    }
                }
            }
        }
    }

    fun updateMarkdown(updatedText: String) {
        val current = _uiState.value
        if (current is MarkItDownUiState.Success) {
            _uiState.value = current.copy(markdown = updatedText)
            _history.update { items ->
                items.map { item ->
                    if (item.id == current.historyId) item.copy(markdown = updatedText) else item
                }
            }
        }
    }

    fun resetEdits() {
        val current = _uiState.value
        if (current is MarkItDownUiState.Success) {
            _uiState.value = current.copy(markdown = current.originalMarkdown)
            _history.update { items ->
                items.map { item ->
                    if (item.id == current.historyId) {
                        item.copy(markdown = item.originalMarkdown)
                    } else {
                        item
                    }
                }
            }
        }
    }

    fun openHistoryItem(item: ConversionHistoryItem) {
        conversionJob?.cancel()
        _uiState.value = MarkItDownUiState.Success(
            historyId = item.id,
            fileName = item.fileName,
            markdown = item.markdown,
            originalMarkdown = item.originalMarkdown,
            elapsedMs = item.elapsedMs,
            sourceLabel = item.sourceLabel
        )
    }

    fun removeHistoryItem(id: String) {
        _history.update { items -> items.filterNot { it.id == id } }
    }

    fun clearHistory() {
        _history.value = emptyList()
    }

    fun resetToIdle() {
        conversionJob?.cancel()
        _uiState.value = MarkItDownUiState.Idle
    }

    fun saveMarkdownToUri(
        destinationUri: Uri,
        onResult: (success: Boolean, message: String) -> Unit
    ) {
        val current = _uiState.value
        if (current !is MarkItDownUiState.Success) {
            onResult(false, "No Markdown output available to save.")
            return
        }

        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    FileCacheHelper.writeMarkdownToUri(
                        context = getApplication(),
                        uri = destinationUri,
                        markdown = current.markdown
                    )
                }
            }
            outcome.fold(
                onSuccess = { onResult(true, "Saved Markdown file successfully.") },
                onFailure = { error ->
                    onResult(false, "Failed to save file: ${error.message ?: "Unknown error"}")
                }
            )
        }
    }

    fun suggestedOutputFileName(): String {
        val current = _uiState.value
        return if (current is MarkItDownUiState.Success) {
            FileCacheHelper.buildSuggestedMarkdownFileName(current.fileName)
        } else {
            "converted_document.md"
        }
    }
}
