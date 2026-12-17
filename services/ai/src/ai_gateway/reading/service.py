"""Reading one document: its pages, one question to the provider, every answer checked."""

import time
from collections.abc import Sequence

import anyio
from pydantic import BaseModel, ConfigDict

from ai_gateway.log import get_logger
from ai_gateway.reading import answers, pages
from ai_gateway.reading.fields import FieldRead, FieldResult, FieldToRead
from ai_gateway.reading.providers import Provider, ProviderName, Question

log = get_logger(__name__)


class Reading(BaseModel):
    """The contract's `Reading`."""

    model_config = ConfigDict(frozen=True)
    provider: ProviderName
    model: str
    modelVersion: str  # noqa: N815 - the contract's name
    pages: int
    durationMs: int  # noqa: N815
    fields: list[FieldResult]


async def read(content: bytes, fields: Sequence[FieldToRead], provider: Provider) -> Reading:
    """Raises pages' errors for a file that can't be read, and the provider's own errors."""
    started = time.monotonic()
    # Rendering is CPU work: a worker thread keeps the event loop free for other requests.
    document = await anyio.to_thread.run_sync(pages.pages, content)
    # A repeated id is asked once, and answered once per entry asked for.
    asked = tuple({field.id: field for field in fields}.values())
    question = Question(answers.prompt(asked, len(document)), document.images, asked)
    answer = await provider.ask(question)
    results = answers.results(fields, answers.parse(answer.text), len(document))
    duration_ms = round((time.monotonic() - started) * 1000)
    # Counts only: values and evidence are personal data and never logged.
    log.info(
        "document read",
        provider=provider.name,
        model=answer.model,
        pages=len(document),
        duration_ms=duration_ms,
        read=sum(isinstance(result, FieldRead) for result in results),
        not_read=sum(not isinstance(result, FieldRead) for result in results),
    )
    return Reading(
        provider=provider.name,
        model=answer.model,
        modelVersion=answer.model_version,
        pages=len(document),
        durationMs=duration_ms,
        fields=results,
    )
