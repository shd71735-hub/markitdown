"""Lightweight Android-safe pypdfium2 shim for MarkItDown Mobile.

`pdfplumber` lists `pypdfium2` as a package requirement solely for optional
page-to-image rendering (`page.to_image()`), which MarkItDown's PdfConverter
never invokes (it uses pdfminer.six text & table extraction). This shim
satisfies pip dependency resolution without desktop PDFium native binaries.
"""

__version__ = "5.13.0"


class PdfDocument:
    """Placeholder for pypdfium2.PdfDocument (image rendering is unsupported on Android)."""

    def __init__(self, *args, **kwargs) -> None:
        raise NotImplementedError(
            "PDF rasterization via pypdfium2 is disabled in MarkItDown Mobile; "
            "text and table extraction run via pdfminer.six and pdfplumber."
        )
