package com.markitdown.mobile.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.UUID

data class StagedDocument(
    val file: File,
    val displayName: String,
    val mimeType: String,
    val extension: String,
    val sizeBytes: Long
)

object FileCacheHelper {

    private const val STAGING_DIR_NAME = "markitdown_staging"
    private const val COPY_BUFFER_SIZE = 16 * 1024

    private val INVALID_FILENAME_CHARS = setOf('\\', '/', ':', '*', '?', '"', '<', '>', '|')

    private val EXTENSION_BY_MIME: Map<String, String> = mapOf(
        "application/pdf" to "pdf",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "docx",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" to "xlsx",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation" to "pptx",
        "text/html" to "html",
        "application/xhtml+xml" to "html",
        "text/csv" to "csv",
        "text/comma-separated-values" to "csv",
        "application/csv" to "csv",
        "application/json" to "json",
        "text/json" to "json",
        "application/xml" to "xml",
        "text/xml" to "xml",
        "application/epub+zip" to "epub",
        "text/plain" to "txt",
        "text/markdown" to "md",
        "application/zip" to "zip",
        "application/x-zip-compressed" to "zip"
    )

    /**
     * Copies a Scoped Storage [Uri] into an app-private cache file while preserving
     * a clean filename and extension for MarkItDown's format detection.
     */
    @Throws(IOException::class)
    fun stageUriToCache(context: Context, uri: Uri): StagedDocument {
        val resolver = context.contentResolver
        val detectedMime = resolver.getType(uri).orEmpty()

        var rawDisplayName: String? = null
        var queriedSize: Long = -1L

        resolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex >= 0) {
                    rawDisplayName = cursor.getString(nameIndex)
                }
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                    queriedSize = cursor.getLong(sizeIndex)
                }
            }
        }

        val fallbackName = uri.lastPathSegment
            ?.substringAfterLast('/')
            ?.substringAfterLast(':')
            ?.takeIf { it.isNotBlank() }
            ?: "document"

        val baseName = sanitizeFileName(rawDisplayName?.takeIf { it.isNotBlank() } ?: fallbackName)
        val existingExt = baseName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            .takeIf { baseName.contains('.') && it.length in 1..10 && it.all(Char::isLetterOrDigit) }

        val inferredExt = existingExt
            ?: EXTENSION_BY_MIME[detectedMime.lowercase(Locale.ROOT)]
            ?: MimeTypeMap.getSingleton().getExtensionFromMimeType(detectedMime.lowercase(Locale.ROOT))
            ?: ""

        val finalDisplayName = if (existingExt != null || inferredExt.isBlank()) {
            baseName
        } else {
            "$baseName.$inferredExt"
        }

        val stagingDir = File(context.cacheDir, STAGING_DIR_NAME).apply { mkdirs() }
        val stagedFile = File(stagingDir, "${UUID.randomUUID().toString().take(8)}_$finalDisplayName")

        var totalBytesCopied = 0L
        val inputStream = resolver.openInputStream(uri)
            ?: throw IOException("Unable to open the selected document stream.")

        inputStream.use { input ->
            stagedFile.outputStream().use { output ->
                val buffer = ByteArray(COPY_BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                    totalBytesCopied += read
                }
                output.flush()
            }
        }

        val finalSize = if (totalBytesCopied > 0L) totalBytesCopied else queriedSize.coerceAtLeast(0L)
        return StagedDocument(
            file = stagedFile,
            displayName = finalDisplayName,
            mimeType = detectedMime,
            extension = inferredExt,
            sizeBytes = finalSize
        )
    }

    /**
     * Writes converted Markdown text as UTF-8 to a user-selected [CreateDocument] URI.
     */
    @Throws(IOException::class)
    fun writeMarkdownToUri(context: Context, uri: Uri, markdown: String) {
        val outputStream = context.contentResolver.openOutputStream(uri, "wt")
            ?: context.contentResolver.openOutputStream(uri)
            ?: throw IOException("Unable to open destination file for writing.")

        outputStream.use { stream ->
            stream.write(markdown.toByteArray(Charsets.UTF_8))
            stream.flush()
        }
    }

    fun deleteStagedFile(file: File?) {
        if (file != null && file.exists()) {
            runCatching { file.delete() }
        }
    }

    fun clearStaleCache(context: Context) {
        val stagingDir = File(context.cacheDir, STAGING_DIR_NAME)
        if (stagingDir.exists() && stagingDir.isDirectory) {
            stagingDir.listFiles()?.forEach { child ->
                runCatching { child.delete() }
            }
        }
    }

    fun buildSuggestedMarkdownFileName(sourceFileName: String): String {
        val stem = sourceFileName.substringBeforeLast('.').ifBlank { "converted_document" }
        return "${sanitizeFileName(stem)}.md"
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "Unknown size"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 1.0 -> String.format(Locale.US, "%.2f MB", mb)
            kb >= 1.0 -> String.format(Locale.US, "%.1f KB", kb)
            else -> "$bytes B"
        }
    }

    private fun sanitizeFileName(raw: String): String {
        val cleaned = buildString(raw.length) {
            for (ch in raw) {
                if (ch in INVALID_FILENAME_CHARS || ch.isISOControl()) {
                    append('_')
                } else {
                    append(ch)
                }
            }
        }
            .trim()
            .trimStart('.')
        return cleaned.ifBlank { "document" }.take(120)
    }
}
