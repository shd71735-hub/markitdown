"""Offline document-to-Markdown conversion bridge for MarkItDown Mobile.

This module is invoked from Kotlin via Chaquopy on a background IO dispatcher.
It safely wraps Microsoft's MarkItDown library and registers a lightweight
pure-Python openpyxl converter for .xlsx spreadsheets (eliminating ~30 MB of
pandas + numpy native binaries from the APK).
"""

from __future__ import annotations

import json
import os
import threading
import time
import traceback
from pathlib import Path
from typing import Any, BinaryIO, List, Optional

import openpyxl
from markitdown import DocumentConverter, DocumentConverterResult, MarkItDown, StreamInfo
from markitdown._exceptions import (
    FileConversionException,
    MissingDependencyException,
    UnsupportedFormatException,
)

SUPPORTED_FORMATS_LABEL = "PDF, DOCX, XLSX, PPTX, HTML, CSV, JSON, XML, EPUB, TXT, ZIP"

_LOCK = threading.Lock()
_CONVERTER_INSTANCE: Optional[MarkItDown] = None


def _escape_md_cell(value: Any) -> str:
    if value is None:
        return ""
    text = str(value).replace("\r\n", "\n").replace("\r", "\n")
    text = text.replace("|", "\\|").replace("\n", "<br>")
    return text.strip()


class OpenpyxlXlsxConverter(DocumentConverter):
    """Lightweight pure-Python .xlsx -> Markdown table converter (no pandas/numpy)."""

    _ACCEPTED_MIMES = (
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    )

    def accepts(
        self,
        file_stream: BinaryIO,
        stream_info: StreamInfo,
        **kwargs: Any,
    ) -> bool:
        ext = (stream_info.extension or "").lower()
        mime = (stream_info.mimetype or "").lower()
        return ext == ".xlsx" or any(mime.startswith(p) for p in self._ACCEPTED_MIMES)

    def convert(
        self,
        file_stream: BinaryIO,
        stream_info: StreamInfo,
        **kwargs: Any,
    ) -> DocumentConverterResult:
        wb = openpyxl.load_workbook(file_stream, read_only=True, data_only=True)
        sections: List[str] = []
        try:
            for sheet_name in wb.sheetnames:
                ws = wb[sheet_name]
                rows: List[List[str]] = []
                max_cols = 0

                for raw_row in ws.iter_rows(values_only=True):
                    cells = [_escape_md_cell(c) for c in raw_row]
                    while cells and cells[-1] == "":
                        cells.pop()
                    if any(cells):
                        rows.append(cells)
                        if len(cells) > max_cols:
                            max_cols = len(cells)

                if not rows or max_cols == 0:
                    continue

                padded = [r + [""] * (max_cols - len(r)) for r in rows]
                header = padded[0]
                separator = ["---"] * max_cols
                lines = [
                    f"## {sheet_name}",
                    "",
                    "| " + " | ".join(header) + " |",
                    "| " + " | ".join(separator) + " |",
                ]
                for body_row in padded[1:]:
                    lines.append("| " + " | ".join(body_row) + " |")
                sections.append("\n".join(lines))
        finally:
            wb.close()

        return DocumentConverterResult(markdown="\n\n".join(sections))


def _get_converter() -> MarkItDown:
    """Return a lazily initialized offline MarkItDown singleton."""
    global _CONVERTER_INSTANCE
    if _CONVERTER_INSTANCE is None:
        with _LOCK:
            if _CONVERTER_INSTANCE is None:
                md = MarkItDown(enable_plugins=False)
                # Higher priority (-1.0 < 0.0) so .xlsx files (standalone or inside .zip)
                # use our lightweight openpyxl converter instead of pandas.
                md.register_converter(OpenpyxlXlsxConverter(), priority=-1.0)
                _CONVERTER_INSTANCE = md
    return _CONVERTER_INSTANCE


def _normalize_extension(file_path: str, extension: str) -> Optional[str]:
    ext = (extension or "").strip().lower()
    if not ext:
        ext = Path(file_path).suffix.lower()
    if ext and not ext.startswith("."):
        ext = f".{ext}"
    return ext or None


def _normalize_markdown(text: str) -> str:
    """Normalize line endings and trim excessive outer whitespace."""
    normalized = text.replace("\r\n", "\n").replace("\r", "\n")
    return normalized.strip()


def _error_response(message: str, error_type: str, detail: str = "") -> str:
    return json.dumps(
        {
            "ok": False,
            "error": message,
            "error_type": error_type,
            "detail": detail,
        },
        ensure_ascii=False,
    )


def convert_file(
    file_path: str,
    mime_type: str = "",
    extension: str = "",
    display_name: str = "",
) -> str:
    """Convert a local staged document file into Markdown and return JSON."""
    started = time.perf_counter()

    if not file_path or not os.path.isfile(file_path):
        return _error_response(
            message="The selected file could not be accessed on the device.",
            error_type="FileNotFoundError",
            detail=f"Missing staged file: {file_path}",
        )

    try:
        file_size = os.path.getsize(file_path)
    except OSError as exc:
        return _error_response(
            message="Could not read the selected file's metadata.",
            error_type=type(exc).__name__,
            detail=str(exc),
        )

    if file_size == 0:
        return _error_response(
            message="The selected file is empty (0 bytes) and has no content to convert.",
            error_type="EmptyFileError",
        )

    resolved_ext = _normalize_extension(file_path, extension)
    resolved_mime = (mime_type or "").strip().lower() or None
    if resolved_mime == "application/octet-stream":
        resolved_mime = None
    resolved_name = (display_name or "").strip() or os.path.basename(file_path)

    stream_info = StreamInfo(
        extension=resolved_ext,
        mimetype=resolved_mime,
        filename=resolved_name,
        local_path=file_path,
    )

    try:
        md = _get_converter()
        result = md.convert_local(file_path, stream_info=stream_info)
        markdown_text = _normalize_markdown(result.text_content or "")
        elapsed_ms = int((time.perf_counter() - started) * 1000)

        if not markdown_text:
            hint = ""
            if resolved_ext == ".pdf":
                hint = (
                    " If this is a scanned or image-only PDF, it contains no "
                    "embedded text layer for offline extraction."
                )
            return _error_response(
                message=f"Conversion completed, but no readable text was found in this file.{hint}",
                error_type="EmptyOutputError",
            )

        return json.dumps(
            {
                "ok": True,
                "markdown": markdown_text,
                "title": result.title or "",
                "elapsed_ms": elapsed_ms,
            },
            ensure_ascii=False,
        )

    except UnsupportedFormatException as exc:
        return _error_response(
            message=(
                f"This file format ({resolved_ext or resolved_mime or 'unknown'}) is not supported. "
                f"Supported formats: {SUPPORTED_FORMATS_LABEL}."
            ),
            error_type="UnsupportedFormatException",
            detail=str(exc),
        )

    except MissingDependencyException as exc:
        return _error_response(
            message=(
                f"This file format ({resolved_ext or 'unknown'}) requires an optional "
                f"backend that is not bundled in the offline mobile build."
            ),
            error_type="MissingDependencyException",
            detail=str(exc),
        )

    except FileConversionException as exc:
        raw = str(exc)
        lower = raw.lower()
        if "password" in lower or "encrypt" in lower:
            friendly = "This document appears to be password-protected or encrypted and cannot be converted."
        else:
            friendly = (
                "MarkItDown could not parse this document. The file may be corrupted, "
                "password-protected, or in an unsupported variant."
            )
        return _error_response(
            message=friendly,
            error_type="FileConversionException",
            detail=raw,
        )

    except MemoryError:
        return _error_response(
            message="This document is too large to process within the device's available memory.",
            error_type="MemoryError",
        )

    except Exception as exc:
        raw = str(exc)
        lower = raw.lower()
        if "password" in lower or "encrypt" in lower:
            friendly = "This document appears to be password-protected or encrypted."
        elif "badzipfile" in type(exc).__name__.lower() or "not a zip file" in lower:
            friendly = "This archive or Office file appears to be corrupted or incomplete."
        else:
            friendly = f"Unexpected conversion error: {raw or type(exc).__name__}"
        return _error_response(
            message=friendly,
            error_type=type(exc).__name__,
            detail=traceback.format_exc(),
        )
