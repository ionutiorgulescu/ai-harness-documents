"""The models that read and check: Ollama on this machine, the Claude API, or a fake (ADR 0035).

A provider gets the prompt and the page images and returns the model's text, with which model
answered and what pins it. It never checks the answer: `answers` does for `/read`, and
`ai_gateway.checking` for `/check`, the same way for every provider.
"""

import base64
import json
from collections.abc import Mapping, Sequence
from dataclasses import dataclass
from typing import Literal, Protocol

import anthropic
import httpx2
from anthropic.types.beta import (
    BetaContentBlockParam,
    BetaImageBlockParam,
    BetaTextBlockParam,
    BetaUserMessageParam,
)

from ai_gateway.reading.answers import UnusableAnswerError
from ai_gateway.reading.fields import FieldToRead

ProviderName = Literal["ollama", "claude", "fake"]


class ProviderUnavailableError(Exception):
    """The provider can't be reached or can't answer now. Trying again later may help."""


class ProviderTooSlowError(Exception):
    """No answer within the gateway's time limit."""


@dataclass(frozen=True)
class Question:
    """What a provider is asked: a prompt and pages. Real providers only send those two; the
    fields to read or the ids of the questions to check are there for the fake to answer."""

    prompt: str
    images: tuple[bytes, ...]  # PNG, one per page
    fields: tuple[FieldToRead, ...] = ()
    checks: tuple[str, ...] = ()  # rule ids, for `/check`


@dataclass(frozen=True)
class Answer:
    text: str
    model: str
    model_version: str


class Provider(Protocol):
    @property
    def name(self) -> ProviderName: ...

    @property
    def model(self) -> str:
        """The model as configured, named even when no answer came back."""
        ...

    async def ask(self, question: Question) -> Answer: ...

    async def aclose(self) -> None:
        """Close the provider's HTTP client, at shutdown."""


class Ollama:
    """Ollama's chat API, with the model's thinking off and temperature 0, for steady reading."""

    def __init__(self, client: httpx2.AsyncClient, model: str) -> None:
        self._client = client
        self._model = model
        self._digest: str | None = None

    @property
    def name(self) -> ProviderName:
        return "ollama"

    @property
    def model(self) -> str:
        return self._model

    async def ask(self, question: Question) -> Answer:
        body = {
            "model": self._model,
            "stream": False,
            "think": False,
            "options": {"temperature": 0},
            "messages": [
                {
                    "role": "user",
                    "content": question.prompt,
                    "images": [base64.b64encode(image).decode() for image in question.images],
                }
            ],
        }
        response = await self._send("POST", "/api/chat", body)
        if response.status_code == 404:
            raise ProviderUnavailableError(f"The model {self._model} isn't pulled in Ollama.")
        if response.status_code != 200:
            raise ProviderUnavailableError(f"Ollama answered {response.status_code}.")
        try:
            content = response.json()["message"]["content"]
        except (ValueError, KeyError, TypeError) as error:
            raise UnusableAnswerError("Ollama's answer isn't the chat answer expected.") from error
        if not isinstance(content, str):
            raise UnusableAnswerError("Ollama's answer has no text.")
        return Answer(text=content, model=self._model, model_version=await self._version())

    async def aclose(self) -> None:
        await self._client.aclose()

    async def _version(self) -> str:
        """The model's digest, as `ollama list` shows it: it changes when the model does."""
        if self._digest is None:
            response = await self._send("GET", "/api/tags", None)
            models = response.json().get("models", []) if response.status_code == 200 else []
            digests = [m.get("digest", "") for m in models if m.get("name") == self._model]
            self._digest = digests[0][:12] if digests and digests[0] else "unknown"
        return self._digest

    async def _send(self, method: str, path: str, body: object) -> httpx2.Response:
        try:
            return await self._client.request(method, path, json=body)
        except httpx2.TimeoutException as error:
            raise ProviderTooSlowError from error
        except httpx2.TransportError as error:
            raise ProviderUnavailableError("Ollama did not answer at its address.") from error


class Claude:
    """The Claude API, through Anthropic's SDK.

    No temperature: the current models refuse one that isn't the default, so steadiness comes
    from the prompt and the checks. Adaptive thinking at medium effort reads small print and
    stamps carefully without the cost of high. If the model declines a document, the API
    retries it on another model inside the same call (server-side fallback), and `modelVersion`
    then names the model that answered.
    """

    MAX_TOKENS = 16_000  # thinking plus the JSON answer; a document's answer is a few hundred

    def __init__(self, client: anthropic.AsyncAnthropic, model: str) -> None:
        self._client = client
        self._model = model

    @property
    def name(self) -> ProviderName:
        return "claude"

    @property
    def model(self) -> str:
        return self._model

    async def ask(self, question: Question) -> Answer:
        content: list[BetaContentBlockParam] = [
            BetaImageBlockParam(
                type="image",
                source={
                    "type": "base64",
                    "media_type": "image/png",
                    "data": base64.standard_b64encode(image).decode(),
                },
            )
            for image in question.images
        ]
        content.append(BetaTextBlockParam(type="text", text=question.prompt))
        try:
            response = await self._client.beta.messages.create(
                model=self._model,
                max_tokens=self.MAX_TOKENS,
                thinking={"type": "adaptive"},
                output_config={"effort": "medium"},
                betas=["server-side-fallback-2026-07-01"],
                fallbacks="default",
                messages=[BetaUserMessageParam(role="user", content=content)],
            )
        except anthropic.APITimeoutError as error:
            raise ProviderTooSlowError from error
        except anthropic.APIConnectionError as error:
            raise ProviderUnavailableError("The Claude API did not answer.") from error
        except anthropic.AuthenticationError as error:
            raise ProviderUnavailableError("The Claude API refused the key.") from error
        except anthropic.APIStatusError as error:
            # Rate limits and overload (429, 529, 5xx) after the SDK's own retries, or a request
            # the API rejected (4xx). Only the status: the API's message may quote the request.
            raise ProviderUnavailableError(
                f"The Claude API answered {error.status_code}."
            ) from error
        if response.stop_reason == "refusal":
            raise UnusableAnswerError("The model declined the document.")
        if response.stop_reason == "max_tokens":
            raise UnusableAnswerError("The answer was cut off.")
        text = "".join(block.text for block in response.content if block.type == "text")
        return Answer(text=text, model=self._model, model_version=response.model)

    async def aclose(self) -> None:
        await self._client.close()


class Fake:
    """Answers as a model would, from values given to it: for tests, and CI without a model.

    A field with no value given is answered as not found, and a question with no verdict given
    as unsure. `text` replaces the whole answer and `error` is raised instead, to test what
    happens when a model goes wrong.
    """

    def __init__(
        self,
        values: Mapping[str, object] | None = None,
        *,
        verdicts: Mapping[str, Literal["yes", "no"]] | None = None,
        text: str | None = None,
        error: Exception | None = None,
    ) -> None:
        self._values = dict(values or {})
        self._verdicts = dict(verdicts or {})
        self._text = text
        self._error = error
        self.questions: list[Question] = []

    @property
    def name(self) -> ProviderName:
        return "fake"

    @property
    def model(self) -> str:
        return "fake"

    async def ask(self, question: Question) -> Answer:
        self.questions.append(question)
        if self._error is not None:
            raise self._error
        if self._text is not None:
            text = self._text
        elif question.checks:
            text = _fenced(self._checked(question.checks))
        else:
            text = _fenced(self._answer(question.fields))
        return Answer(text=text, model="fake", model_version="fake")

    async def aclose(self) -> None:
        pass

    def _answer(self, fields: Sequence[FieldToRead]) -> dict[str, object]:
        answer: dict[str, object] = {}
        for field in fields:
            if field.id in self._values:
                value = self._values[field.id]
                answer[field.id] = {"value": value, "evidence": f"{field.label} {value}", "page": 1}
            else:
                answer[field.id] = {"value": None, "reason": "not-found"}
        return answer

    def _checked(self, rule_ids: Sequence[str]) -> dict[str, object]:
        answer: dict[str, object] = {}
        for rule_id in rule_ids:
            if rule_id in self._verdicts:
                verdict = self._verdicts[rule_id]
                answer[rule_id] = {"answer": verdict, "evidence": f"seen for {rule_id}", "page": 1}
            else:
                answer[rule_id] = {"answer": "unsure"}
        return answer


def _fenced(answer: dict[str, object]) -> str:
    """As local models tend to write it: inside a ```json fence."""
    return "```json\n" + json.dumps(answer, ensure_ascii=False, indent=2) + "\n```"
