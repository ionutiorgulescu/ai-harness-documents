"""Checking one document: its pages, one question to the provider, every answer checked.

An answer that can't be used, or a provider that declines, makes every question `unsure` rather
than an error: sending the same document again would get the same answer, so the application
goes to an admin instead (ADR 0040). Only a provider that is down or too slow is an error.
"""

import time
from collections.abc import Sequence

import anyio
from pydantic import BaseModel, ConfigDict

from ai_gateway.checking import questions as asking
from ai_gateway.checking.questions import AnswerGiven, CheckAnswer, RuleQuestion
from ai_gateway.log import get_logger
from ai_gateway.reading import answers, pages
from ai_gateway.reading.answers import UnusableAnswerError
from ai_gateway.reading.providers import Provider, ProviderName, Question

log = get_logger(__name__)


class Check(BaseModel):
    """The contract's `Check`."""

    model_config = ConfigDict(frozen=True)
    provider: ProviderName
    model: str
    modelVersion: str  # noqa: N815 - the contract's name
    pages: int
    durationMs: int  # noqa: N815
    answers: list[CheckAnswer]


async def check(content: bytes, to_ask: Sequence[RuleQuestion], provider: Provider) -> Check:
    """Raises pages' errors for a file that can't be read, and the provider's own errors."""
    started = time.monotonic()
    document = await anyio.to_thread.run_sync(pages.pages, content)
    # A repeated id is asked once, and answered once per question sent.
    asked = tuple({question.id: question for question in to_ask}.values())
    question = Question(
        asking.prompt(asked, len(document)),
        document.images,
        checks=tuple(question.id for question in asked),
    )
    model, model_version = provider.model, "unknown"
    try:
        answer = await provider.ask(question)
        model, model_version = answer.model, answer.model_version
        results = asking.results(to_ask, answers.parse(answer.text), len(document))
    except UnusableAnswerError as error:
        results = asking.all_unsure(to_ask, str(error))
    duration_ms = round((time.monotonic() - started) * 1000)
    # Counts only: evidence is personal data and never logged.
    log.info(
        "document checked",
        provider=provider.name,
        model=model,
        pages=len(document),
        duration_ms=duration_ms,
        yes=sum(isinstance(r, AnswerGiven) and r.answer == "yes" for r in results),
        no=sum(isinstance(r, AnswerGiven) and r.answer == "no" for r in results),
        unsure=sum(not isinstance(r, AnswerGiven) for r in results),
    )
    return Check(
        provider=provider.name,
        model=model,
        modelVersion=model_version,
        pages=len(document),
        durationMs=duration_ms,
        answers=results,
    )
