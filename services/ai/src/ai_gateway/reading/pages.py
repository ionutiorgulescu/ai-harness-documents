"""A document's pages as images: PDFs rendered page by page, a photo used as it is.

The kind of file is judged by its first bytes, never by its name or the type it was sent with.
"""

import io
from dataclasses import dataclass

import pypdfium2
from PIL import Image, ImageOps, UnidentifiedImageError

MAX_BYTES = 25 * 1024 * 1024
MAX_PAGES = 10
DPI = 150  # enough to read small print; a page is about 1240 x 1754 pixels
LONGEST_SIDE = 2000  # larger images cost the model time and tokens, and read no better

_PDF = b"%PDF-"
_JPEG = b"\xff\xd8\xff"
_PNG = b"\x89PNG\r\n\x1a\n"


class FileTooLargeError(Exception):
    """More than MAX_BYTES."""


class UnsupportedFileError(Exception):
    """Not a PDF, a JPEG or a PNG."""


class UnreadableFileError(Exception):
    """A damaged or password-protected file, or too many pages. The message says which."""


@dataclass(frozen=True)
class Pages:
    images: tuple[bytes, ...]  # PNG, one per page

    def __len__(self) -> int:
        return len(self.images)


def kind(content: bytes) -> str:
    if content.startswith(_PDF):
        return "pdf"
    if content.startswith(_JPEG):
        return "jpeg"
    if content.startswith(_PNG):
        return "png"
    raise UnsupportedFileError


def pages(content: bytes) -> Pages:
    """The file's pages as PNG images. Raises one of this module's errors when it can't."""
    if len(content) > MAX_BYTES:
        raise FileTooLargeError
    if kind(content) == "pdf":
        return Pages(tuple(_png(image) for image in _rendered(content)))
    try:
        with Image.open(io.BytesIO(content)) as photo:
            photo.load()
            upright = ImageOps.exif_transpose(photo)  # phone photos store their rotation apart
            return Pages((_png(upright),))
    except (UnidentifiedImageError, OSError) as error:
        raise UnreadableFileError("The image can't be opened.") from error


def _rendered(content: bytes) -> list[Image.Image]:
    try:
        pdf = pypdfium2.PdfDocument(content)
    except pypdfium2.PdfiumError as error:
        raise UnreadableFileError(
            "The PDF can't be opened: damaged or password-protected."
        ) from error
    try:
        count = len(pdf)
        if count == 0:
            raise UnreadableFileError("The PDF has no pages.")
        if count > MAX_PAGES:
            raise UnreadableFileError(
                f"A document may have at most {MAX_PAGES} pages; this one has {count}."
            )
        return [pdf[index].render(scale=DPI / 72).to_pil() for index in range(count)]
    finally:
        pdf.close()


def _png(image: Image.Image) -> bytes:
    image = image.convert("RGB")
    image.thumbnail((LONGEST_SIDE, LONGEST_SIDE))  # only ever shrinks
    out = io.BytesIO()
    image.save(out, "PNG", optimize=True)
    return out.getvalue()
