"""`POST /read`: one document's fields, read by the configured provider (ADR 0034).

The HTTP layer only parses the request and turns errors into the contract's problems; the
reading itself is `ai_gateway.reading.service`. Like a NestJS controller over a service.
"""

from typing import Annotated

from fastapi import APIRouter, File, Form, Request, UploadFile
from fastapi.responses import JSONResponse
from pydantic import TypeAdapter, ValidationError

from ai_gateway.api.problems import problem
from ai_gateway.reading import pages, service
from ai_gateway.reading.answers import UnusableAnswerError
from ai_gateway.reading.fields import FieldToRead
from ai_gateway.reading.providers import (
    Provider,
    ProviderTooSlowError,
    ProviderUnavailableError,
)

router = APIRouter(tags=["reading"])

_FIELD = TypeAdapter(FieldToRead)
MAX_FIELDS = 50


@router.post("/read", response_model=None)
async def read(
    request: Request,
    file: Annotated[UploadFile, File()],
    # One `fields` part per field, each a JSON object: OpenAPI's way of sending an array in
    # multipart/form-data, and what the contract says.
    fields: Annotated[list[str], Form()],
) -> JSONResponse:
    try:
        to_read = [_FIELD.validate_json(part) for part in fields]
    except ValidationError:
        return problem(400, "Bad request", 'A "fields" part isn\'t a valid field.')
    if not 1 <= len(to_read) <= MAX_FIELDS:
        return problem(400, "Bad request", f"Send between 1 and {MAX_FIELDS} fields.")
    if file.size is not None and file.size > pages.MAX_BYTES:
        return _too_large()
    content = await file.read(pages.MAX_BYTES + 1)
    provider: Provider = request.app.state.provider
    timeout: int = request.app.state.settings.ai_read_timeout_seconds
    try:
        reading = await service.read(content, to_read, provider)
    except pages.FileTooLargeError:
        return _too_large()
    except pages.UnsupportedFileError:
        return problem(415, "Unsupported file", "Send a PDF, a JPEG or a PNG.")
    except pages.UnreadableFileError as error:
        return problem(422, "Unreadable file", str(error))
    except UnusableAnswerError as error:
        return problem(502, "Unusable answer", str(error))
    except ProviderUnavailableError as error:
        return problem(503, "Provider unavailable", str(error) or None)
    except ProviderTooSlowError:
        return problem(504, "Provider too slow", f"No answer within {timeout} seconds.")
    return JSONResponse(reading.model_dump(mode="json", exclude_none=True))


def _too_large() -> JSONResponse:
    return problem(413, "File too large", "A document may be at most 25 MB.")
