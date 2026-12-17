"""The Claude provider, against answers shaped like the Messages API's: no key, no network.

The SDK is given an HTTP client whose transport answers in the test (`httpx2.MockTransport`,
like `nock` intercepting requests in a Node test), so the SDK itself runs as it would for real.
"""

import json
from collections.abc import Callable

import anthropic
import httpx2
import pytest

from ai_gateway.reading.answers import UnusableAnswerError
from ai_gateway.reading.providers import (
    Claude,
    ProviderTooSlowError,
    ProviderUnavailableError,
    Question,
)

# anyio's pytest plugin (installed with FastAPI) runs the async tests, like Jest awaiting them.
pytestmark = pytest.mark.anyio


@pytest.fixture
def anyio_backend() -> str:
    return "asyncio"


KEY = "sk-ant-test-not-a-real-key"
QUESTION = Question(prompt="Read these fields.", images=(b"page one", b"page two"), fields=())
ANSWER_TEXT = (
    '```json\n{"cnp": {"value": "1900101400012", "evidence": "CNP 1900101400012", "page": 1}}\n```'
)


def message(
    text: str = ANSWER_TEXT, *, stop_reason: str = "end_turn", model: str = "claude-sonnet-5-5"
) -> dict[str, object]:
    """A Messages API response: thinking first (empty, as the API omits it), then the text."""
    return {
        "id": "msg_test",
        "type": "message",
        "role": "assistant",
        "model": model,
        "content": [
            {"type": "thinking", "thinking": "", "signature": "test"},
            {"type": "text", "text": text},
        ],
        "stop_reason": stop_reason,
        "stop_sequence": None,
        "usage": {"input_tokens": 3000, "output_tokens": 120},
    }


type Handler = Callable[[httpx2.Request], httpx2.Response]


def claude(handler: Handler) -> Claude:
    client = anthropic.AsyncAnthropic(
        api_key=KEY,
        max_retries=0,  # the SDK's retries are its own business, and slow a test down
        http_client=httpx2.AsyncClient(transport=httpx2.MockTransport(handler)),
    )
    return Claude(client, "claude-sonnet-5-5")


def answering(body: dict[str, object], status: int = 200) -> Handler:
    return lambda _request: httpx2.Response(status, json=body)


async def test_the_request_holds_every_page_then_the_prompt() -> None:
    seen: list[httpx2.Request] = []

    def handler(request: httpx2.Request) -> httpx2.Response:
        seen.append(request)
        return httpx2.Response(200, json=message())

    answer = await claude(handler).ask(QUESTION)

    assert answer.text == ANSWER_TEXT
    assert answer.model == "claude-sonnet-5-5"
    assert answer.model_version == "claude-sonnet-5-5"
    (request,) = seen
    assert request.url.path == "/v1/messages"
    assert request.headers["authorization"] == f"Bearer {KEY}"
    assert "server-side-fallback-2026-07-01" in request.headers["anthropic-beta"]
    body = json.loads(request.content)
    assert body["model"] == "claude-sonnet-5-5"
    assert body["fallbacks"] == "default"
    assert body["thinking"] == {"type": "adaptive"}
    assert body["output_config"] == {"effort": "medium"}
    assert "temperature" not in body
    content = body["messages"][0]["content"]
    assert [block["type"] for block in content] == ["image", "image", "text"]
    assert content[0]["source"]["media_type"] == "image/png"
    assert content[-1]["text"] == "Read these fields."


async def test_a_fallback_model_is_recorded_as_the_version() -> None:
    answer = await claude(answering(message(model="claude-sonnet-5"))).ask(QUESTION)
    assert answer.model == "claude-sonnet-5-5"
    assert answer.model_version == "claude-sonnet-5"


@pytest.mark.parametrize(
    ("stop_reason", "detail"),
    [("refusal", "declined"), ("max_tokens", "cut off")],
)
async def test_a_refused_or_cut_answer_is_unusable(stop_reason: str, detail: str) -> None:
    with pytest.raises(UnusableAnswerError, match=detail):
        await claude(answering(message("", stop_reason=stop_reason))).ask(QUESTION)


@pytest.mark.parametrize(
    ("status", "detail"),
    [
        (401, "refused the key"),
        (429, "answered 429"),
        (529, "answered 529"),
        (500, "answered 500"),
    ],
)
async def test_api_errors_mean_try_later(status: int, detail: str) -> None:
    error: dict[str, object] = {
        "type": "error",
        "error": {"type": "some_error", "message": "quoted request"},
    }
    with pytest.raises(ProviderUnavailableError, match=detail) as caught:
        await claude(answering(error, status)).ask(QUESTION)
    assert "quoted request" not in str(caught.value)


async def test_no_answer_in_time_is_too_slow() -> None:
    def handler(request: httpx2.Request) -> httpx2.Response:
        raise httpx2.ReadTimeout("slow", request=request)

    with pytest.raises(ProviderTooSlowError):
        await claude(handler).ask(QUESTION)


async def test_no_connection_is_unavailable() -> None:
    def handler(request: httpx2.Request) -> httpx2.Response:
        raise httpx2.ConnectError("no route", request=request)

    with pytest.raises(ProviderUnavailableError, match="did not answer"):
        await claude(handler).ask(QUESTION)
