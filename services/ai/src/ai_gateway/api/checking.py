"""`POST /check`: yes-or-no questions about one document, answered by the provider (ADR 0040).

Like `/read`, the HTTP layer only parses the request and turns errors into the contract's
problems; the checking itself is `ai_gateway.checking.service`. There is no 502 here: an answer
that can't be used comes back as `unsure` answers, so the application goes to an admin.
"""

from typing import Annotated

from fastapi import APIRouter, File, Form, Request, UploadFile
from fastapi.responses import JSONResponse
from pydantic import TypeAdapter, ValidationError

from ai_gateway.api import problems
from ai_gateway.api.problems import problem
from ai_gateway.checking import service
from ai_gateway.checking.questions import RuleQuestion
from ai_gateway.reading import pages
from ai_gateway.reading.providers import (
    Provider,
    ProviderTooSlowError,
    ProviderUnavailableError,
)

router = APIRouter(tags=["checking"])

_QUESTION = TypeAdapter(RuleQuestion)
MAX_QUESTIONS = 20


@router.post("/check", response_model=None)
async def check(
    request: Request,
    file: Annotated[UploadFile, File()],
    # One `questions` part per question, each a JSON object, as for `/read`'s fields.
    questions: Annotated[list[str], Form()],
) -> JSONResponse:
    try:
        to_ask = [_QUESTION.validate_json(part) for part in questions]
    except ValidationError:
        return problem(400, "Bad request", 'A "questions" part isn\'t a valid question.')
    if not 1 <= len(to_ask) <= MAX_QUESTIONS:
        return problem(400, "Bad request", f"Send between 1 and {MAX_QUESTIONS} questions.")
    if file.size is not None and file.size > pages.MAX_BYTES:
        return problems.too_large()
    content = await file.read(pages.MAX_BYTES + 1)
    provider: Provider = request.app.state.provider
    timeout: int = request.app.state.settings.ai_read_timeout_seconds
    try:
        checked = await service.check(content, to_ask, provider)
    except pages.FileTooLargeError:
        return problems.too_large()
    except pages.UnsupportedFileError:
        return problems.unsupported_file()
    except pages.UnreadableFileError as error:
        return problems.unreadable(str(error))
    except ProviderUnavailableError as error:
        return problems.provider_unavailable(str(error))
    except ProviderTooSlowError:
        return problems.provider_too_slow(timeout)
    return JSONResponse(checked.model_dump(mode="json", exclude_none=True))
