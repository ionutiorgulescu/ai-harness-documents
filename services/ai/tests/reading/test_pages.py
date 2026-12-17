"""A file's pages: judged by its first bytes, rendered, and refused when it can't be read."""

import io
import random
from datetime import date

import pytest
from PIL import Image

from ai_gateway.reading import pages
from synthetic_documents import draw
from synthetic_documents.cases import make

CASE = make("good", seed=1, today=date(2026, 12, 17))


def pdf(page_count: int) -> bytes:
    sheet = Image.new("RGB", (620, 877), "white")
    out = io.BytesIO()
    sheet.save(out, "PDF", save_all=True, append_images=[sheet] * (page_count - 1))
    return out.getvalue()


def png_size(image: bytes) -> tuple[int, int]:
    with Image.open(io.BytesIO(image)) as opened:
        return opened.size


def test_a_scanned_pdf_becomes_one_image_per_page() -> None:
    out = io.BytesIO()
    draw.sale_contract(CASE, random.Random(1)).save(out, "PDF", resolution=150.0)
    document = pages.pages(out.getvalue())
    assert len(document) == 1
    width, height = png_size(document.images[0])
    assert max(width, height) <= pages.LONGEST_SIDE
    assert height > width  # an A4 page, upright


def test_a_photo_is_one_page_shrunk_to_the_longest_side() -> None:
    big = Image.new("RGB", (4000, 3000), "white")
    out = io.BytesIO()
    big.save(out, "JPEG")
    document = pages.pages(out.getvalue())
    assert len(document) == 1
    assert png_size(document.images[0]) == (2000, 1500)


def test_the_kind_is_judged_by_the_first_bytes() -> None:
    assert pages.kind(b"%PDF-1.7 ...") == "pdf"
    assert pages.kind(b"\xff\xd8\xff\xe0 ...") == "jpeg"
    assert pages.kind(b"\x89PNG\r\n\x1a\n ...") == "png"
    with pytest.raises(pages.UnsupportedFileError):
        pages.pages(b"GIF89a, or a renamed text file")


def test_more_than_ten_pages_is_refused_with_the_count() -> None:
    assert len(pages.pages(pdf(10))) == 10
    with pytest.raises(pages.UnreadableFileError, match="at most 10 pages; this one has 11"):
        pages.pages(pdf(11))


def test_a_damaged_pdf_or_image_is_refused() -> None:
    with pytest.raises(pages.UnreadableFileError, match="damaged or password-protected"):
        pages.pages(b"%PDF-1.7\nnot really a pdf")
    with pytest.raises(pages.UnreadableFileError, match="can't be opened"):
        pages.pages(b"\xff\xd8\xff\xe0 cut short")


def test_a_file_over_25_mb_is_refused_before_it_is_opened() -> None:
    with pytest.raises(pages.FileTooLargeError):
        pages.pages(b"%PDF-" + b"0" * pages.MAX_BYTES)
