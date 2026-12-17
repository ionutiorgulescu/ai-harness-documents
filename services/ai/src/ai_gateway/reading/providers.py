"""The models that read: Ollama on this machine, or a fake for tests (ADR 0035).

A provider gets the prompt and the page images and returns the model's text, with which model
answered and what pins it. It never checks the answer: `answers` does, the same way for all.
"""

import base64
import json
from collections.abc import Mapping, Sequence
from dataclasses import dataclass
from typing import Literal, Protocol

import httpx2

from ai_gateway.reading.answers import UnusableAnswerError
from ai_gateway.reading.fields import FieldToRead

ProviderName = Literal["ollama", "fake"]


class ProviderUnavailableError(Exception):
    """The provider can't be reached or can't answer now. Trying again later may help."""


class ProviderTooSlowError(Exception):
    """No answer within the gateway's time limit."""


@dataclass(frozen=True)
class Question:
    prompt: str
    images: tuple[bytes, ...]  # PNG, one per page
    fields: tuple[FieldToRead, ...]


@dataclass(frozen=True)
class Answer:
    text: str
    model: str
    model_version: str


class Provider(Protocol):
    @property
    def name(self) -> ProviderName: ...

    async def ask(self, question: Question) -> Answer: ...


class Ollama:
    """Ollama's chat API, with the model's thinking off and temperature 0, for steady reading."""

    def __init__(self, client: httpx2.AsyncClient, model: str) -> None:
        self._client = client
        self._model = model
        self._digest: str | None = None

    @property
    def name(self) -> ProviderName:
        return "ollama"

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


class Fake:
    """Answers as a model would, from values given to it: for tests, and CI without a model.

    A field with no value given is answered as not found. `text` replaces the whole answer and
    `error` is raised instead, to test what happens when a model goes wrong.
    """

    def __init__(
        self,
        values: Mapping[str, object] | None = None,
        *,
        text: str | None = None,
        error: Exception | None = None,
    ) -> None:
        self._values = dict(values or {})
        self._text = text
        self._error = error
        self.questions: list[Question] = []

    @property
    def name(self) -> ProviderName:
        return "fake"

    async def ask(self, question: Question) -> Answer:
        self.questions.append(question)
        if self._error is not None:
            raise self._error
        text = self._text if self._text is not None else _fenced(self._answer(question.fields))
        return Answer(text=text, model="fake", model_version="fake")

    def _answer(self, fields: Sequence[FieldToRead]) -> dict[str, object]:
        answer: dict[str, object] = {}
        for field in fields:
            if field.id in self._values:
                value = self._values[field.id]
                answer[field.id] = {"value": value, "evidence": f"{field.label} {value}", "page": 1}
            else:
                answer[field.id] = {"value": None, "reason": "not-found"}
        return answer


def _fenced(answer: dict[str, object]) -> str:
    """As local models tend to write it: inside a ```json fence."""
    return "```json\n" + json.dumps(answer, ensure_ascii=False, indent=2) + "\n```"
