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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MarkItDownViewModel(
    application: Application
) : AndroidViewModel(application) {

    private val repository = MarkItDownRepository()

    private val _uiState = MutableStateFlow<MarkItDownUiState>(MarkItDownUiState.Idle)
    val uiState: StateFlow<MarkItDownUiState> = _uiState.asStateFlow()

    private var conversionJob: Job? = null

    init {
        viewModelScope.launch(Dispatchers.IO) {
            FileCacheHelper.clearStaleCache(getApplication())
        }
    }

    fun convertUri(uri: Uri) {
        conversionJob?.cancel()
        conversionJob = viewModelScope.launch {
            _uiState.value = MarkItDownUiState.Converting(
                fileName = "Reading document…",
                fileSizeLabel = ""
            )

            var staged: StagedDocument? = null
            try {
                staged = withContext(Dispatchers.IO) {
                    FileCacheHelper.stageUriToCache(getApplication(), uri)
                }

                _uiState.value = MarkItDownUiState.Converting(
                    fileName = staged.displayName,
                    fileSizeLabel = FileCacheHelper.formatFileSize(staged.sizeBytes)
                )

                when (val result = repository.convertDocument(staged)) {
                    is ConversionResult.Success -> {
                        _uiState.value = MarkItDownUiState.Success(
                            fileName = staged.displayName,
                            markdown = result.markdown,
                            originalMarkdown = result.markdown,
                            elapsedMs = result.elapsedMs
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
        }
    }

    fun resetEdits() {
        val current = _uiState.value
        if (current is MarkItDownUiState.Success) {
            _uiState.value = current.copy(markdown = current.originalMarkdown)
        }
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
