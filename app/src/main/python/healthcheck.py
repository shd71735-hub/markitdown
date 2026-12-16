"""Phase 1 runtime health check for Chaquopy + MarkItDown Mobile."""

import sys
import traceback


def get_runtime_status() -> str:
    """Verify Python interpreter, MarkItDown import, and core document backends."""
    lines = [f"Python: {sys.version.split()[0]}"]

    try:
        import markitdown
        from markitdown import MarkItDown

        md = MarkItDown()
        version = getattr(markitdown, "__version__", "unknown")
        lines.append(f"MarkItDown: {version} (OK)")
        lines.append(f"Registered converters: {len(md._converters)}")
    except Exception as exc:
        lines.append(f"MarkItDown ERROR: {exc}")
        lines.append(traceback.format_exc())
        return "\n".join(lines)

    backends = [
        ("PDF (pdfminer + pdfplumber)", ("pdfminer", "pdfplumber")),
        ("DOCX (mammoth + lxml)", ("mammoth", "lxml")),
        ("XLSX (pandas + openpyxl)", ("pandas", "openpyxl")),
        ("PPTX (python-pptx)", ("pptx",)),
        ("HTML/XML (bs4 + markdownify + defusedxml)", ("bs4", "markdownify", "defusedxml")),
    ]

    for label, modules in backends:
        try:
            for mod in modules:
                __import__(mod)
            lines.append(f"[OK] {label}")
        except Exception as exc:
            lines.append(f"[MISSING] {label}: {exc}")

    return "\n".join(lines)
