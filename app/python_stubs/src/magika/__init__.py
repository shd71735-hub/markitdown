"""Lightweight Android-safe Magika shim for MarkItDown Mobile.

Microsoft MarkItDown imports `magika` to guess MIME types from raw byte streams,
which normally pulls in `onnxruntime` (~50 MB desktop C++ binary without Android
Chaquopy wheels). Returning `status="failed"` causes MarkItDown to cleanly fall
back to file-extension and MIME-type detection supplied by Android's ContentResolver.
"""

from types import SimpleNamespace
from typing import BinaryIO, Union

__version__ = "0.6.2"


def _unknown_result() -> SimpleNamespace:
    output = SimpleNamespace(
        label="unknown",
        ct_label="unknown",
        mime_type="application/octet-stream",
        group="unknown",
        description="Unknown binary data",
        extensions=[],
        is_text=False,
    )
    return SimpleNamespace(
        status="failed",
        ok=False,
        prediction=SimpleNamespace(output=output, score=0.0),
        output=output,
    )


class Magika:
    """Drop-in no-op replacement for magika.Magika on Android."""

    def __init__(self, *args, **kwargs) -> None:
        pass

    def identify_stream(self, stream: BinaryIO) -> SimpleNamespace:
        return _unknown_result()

    def identify_bytes(self, content: Union[bytes, bytearray]) -> SimpleNamespace:
        return _unknown_result()

    def identify_path(self, path) -> SimpleNamespace:
        return _unknown_result()
