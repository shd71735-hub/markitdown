package com.markitdown.mobile.data

import com.chaquo.python.Python
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

sealed interface ConversionResult {
    data class Success(
        val markdown: String,
        val title: String,
        val elapsedMs: Long
    ) : ConversionResult

    data class Failure(
        val userMessage: String,
        val technicalDetail: String? = null
    ) : ConversionResult
}

class MarkItDownRepository {

    suspend fun convertDocument(stagedDocument: StagedDocument): ConversionResult =
        withContext(Dispatchers.IO) {
            runCatching {
                val py = Python.getInstance()
                val converterModule = py.getModule("converter")
                val rawJson = converterModule.callAttr(
                    "convert_file",
                    stagedDocument.file.absolutePath,
                    stagedDocument.mimeType,
                    stagedDocument.extension,
                    stagedDocument.displayName
                ).toString()

                val json = JSONObject(rawJson)
                if (json.optBoolean("ok", false)) {
                    ConversionResult.Success(
                        markdown = json.optString("markdown", ""),
                        title = json.optString("title", ""),
                        elapsedMs = json.optLong("elapsed_ms", 0L)
                    )
                } else {
                    val message = json.optString(
                        "error",
                        "Unable to convert this document."
                    )
                    val detail = json.optString("detail", "").takeIf { it.isNotBlank() }
                    ConversionResult.Failure(
                        userMessage = message,
                        technicalDetail = detail
                    )
                }
            }.getOrElse { throwable ->
                ConversionResult.Failure(
                    userMessage = "Failed to invoke the offline Python conversion engine.",
                    technicalDetail = throwable.stackTraceToString()
                )
            }
        }
}
