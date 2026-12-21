"""RFC 9457 problem details, as the contract describes them."""

from collections.abc import Mapping

from fastapi.responses import JSONResponse


def problem(
    status: int,
    title: str,
    detail: str | None = None,
    headers: Mapping[str, str] | None = None,
) -> JSONResponse:
    body: dict[str, object] = {"title": title, "status": status}
    if detail is not None:
        body["detail"] = detail
    return JSONResponse(
        body, status_code=status, media_type="application/problem+json", headers=headers
    )


# The contract's shared answers about the file and the provider, for `/read` and `/check`.


def too_large() -> JSONResponse:
    return problem(413, "File too large", "A document may be at most 25 MB.")


def unsupported_file() -> JSONResponse:
    return problem(415, "Unsupported file", "Send a PDF, a JPEG or a PNG.")


def unreadable(detail: str) -> JSONResponse:
    return problem(422, "Unreadable file", detail)


def provider_unavailable(detail: str) -> JSONResponse:
    return problem(503, "Provider unavailable", detail or None)


def provider_too_slow(timeout: int) -> JSONResponse:
    return problem(504, "Provider too slow", f"No answer within {timeout} seconds.")
