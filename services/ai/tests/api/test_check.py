"""`POST /check` over HTTP, with the fake provider in place of a model."""

import json
from collections.abc import Iterator, Sequence

import anthropic
import httpx2
import pytest
from fastapi.testclient import TestClient

from ai_gateway.app import create_app
from ai_gateway.config import Settings
from ai_gateway.reading.answers import UnusableAnswerError
from ai_gateway.reading.providers import (
    Claude,
    Fake,
    ProviderTooSlowError,
    ProviderUnavailableError,
)
from tests.api.test_read import id_card
from tests.support import LogLines

QUESTIONS: list[dict[str, object]] = [
    {"id": "id-card-front", "question": "Is this the front of a Romanian identity card?"},
    {"id": "signed-by-both", "question": "Is it signed by both the seller and the buyer?"},
]


@pytest.fixture
def fake() -> Fake:
    return Fake(verdicts={"id-card-front": "yes"})


@pytest.fixture
def client_with(fake: Fake) -> Iterator[TestClient]:
    app = create_app(Settings(ai_provider="fake"))
    app.state.provider = fake
    with TestClient(app) as client:
        yield client


def send(client: TestClient, content: bytes, questions: Sequence[object]) -> httpx2.Response:
    return client.post(
        "/check",
        files=[("file", ("upload", content, "application/octet-stream"))]
        + [("questions", (None, json.dumps(q), "application/json")) for q in questions],
    )


def test_every_question_is_answered_in_the_order_asked(client_with: TestClient, fake: Fake) -> None:
    response = send(client_with, id_card(), QUESTIONS)

    assert response.status_code == 200
    body = response.json()
    assert body["provider"] == "fake"
    assert body["model"] == "fake"
    assert body["pages"] == 1
    assert body["answers"] == [
        {"id": "id-card-front", "answer": "yes", "evidence": "seen for id-card-front", "page": 1},
        {"id": "signed-by-both", "answer": "unsure", "reason": "model-unsure"},
    ]
    assert len(fake.questions) == 1
    assert fake.questions[0].checks == ("id-card-front", "signed-by-both")
    assert "Is it signed by both" in fake.questions[0].prompt


def test_a_repeated_id_is_asked_once_and_answered_twice(
    client_with: TestClient, fake: Fake
) -> None:
    body = send(client_with, id_card(), [QUESTIONS[0], QUESTIONS[0]]).json()
    assert [answer["id"] for answer in body["answers"]] == ["id-card-front", "id-card-front"]
    assert fake.questions[0].checks == ("id-card-front",)


def test_bad_requests_are_problems(client_with: TestClient) -> None:
    cases = [
        (send(client_with, id_card(), [{"id": "x"}]), 400),
        (send(client_with, id_card(), [{"id": "X!", "question": "Q?"}]), 400),
        (send(client_with, id_card(), [{"id": "x", "question": "Q?", "extra": 1}]), 400),
        (send(client_with, id_card(), [{"id": "x", "question": "q" * 301}]), 400),
        (send(client_with, id_card(), []), 400),
        (send(client_with, id_card(), [QUESTIONS[0]] * 21), 400),
        (send(client_with, b"plain text, not a document", QUESTIONS), 415),
        (send(client_with, b"%PDF-1.7 broken", QUESTIONS), 422),
    ]
    for response, status in cases:
        assert response.status_code == status, response.text
        assert response.headers["content-type"] == "application/problem+json"


@pytest.mark.parametrize(
    ("error", "status"),
    [
        (ProviderUnavailableError("Ollama did not answer at its address."), 503),
        (ProviderTooSlowError(), 504),
    ],
)
def test_a_provider_down_or_too_slow_is_worth_retrying(error: Exception, status: int) -> None:
    app = create_app(Settings(ai_provider="fake"))
    app.state.provider = Fake(error=error)
    with TestClient(app) as client:
        response = send(client, id_card(), QUESTIONS)
    assert response.status_code == status
    assert response.headers["content-type"] == "application/problem+json"


@pytest.mark.parametrize(
    "fake",
    [
        Fake(text="I can't help with that."),
        Fake(error=UnusableAnswerError("The model declined the document.")),
    ],
)
def test_an_unusable_answer_is_unsure_not_an_error(fake: Fake) -> None:
    app = create_app(Settings(ai_provider="fake"))
    app.state.provider = fake
    with TestClient(app) as client:
        response = send(client, id_card(), QUESTIONS)
    assert response.status_code == 200
    answers = response.json()["answers"]
    assert [answer["answer"] for answer in answers] == ["unsure", "unsure"]
    assert {answer["reason"] for answer in answers} == {"unusable-answer"}


def test_evidence_never_reaches_the_logs(client_with: TestClient, json_logs: LogLines) -> None:
    send(client_with, id_card(), QUESTIONS)

    lines = json_logs()
    checked = [line for line in lines if line.get("event") == "document checked"]
    assert len(checked) == 1
    assert (checked[0]["yes"], checked[0]["no"], checked[0]["unsure"]) == (1, 0, 1)
    assert "seen for" not in json.dumps(lines)


def claude_answering(stop_reason: str, text: str) -> Claude:
    message = {
        "id": "msg_test",
        "type": "message",
        "role": "assistant",
        "model": "claude-sonnet-5-5",
        "content": [{"type": "text", "text": text}],
        "stop_reason": stop_reason,
        "stop_sequence": None,
        "usage": {"input_tokens": 3000, "output_tokens": 60},
    }
    sdk = anthropic.AsyncAnthropic(
        api_key="sk-ant-test-not-a-real-key",
        max_retries=0,
        http_client=httpx2.AsyncClient(
            transport=httpx2.MockTransport(lambda _request: httpx2.Response(200, json=message))
        ),
    )
    return Claude(sdk, "claude-sonnet-5-5")


def test_a_check_by_claude_names_the_model_that_answered() -> None:
    answer = {"id-card-front": {"answer": "yes", "evidence": "ROMÂNIA CARTE DE IDENTITATE"}}
    app = create_app(Settings(ai_provider="fake"))
    app.state.provider = claude_answering("end_turn", json.dumps(answer))
    with TestClient(app) as client:
        body = send(client, id_card(), [QUESTIONS[0]]).json()

    assert body["provider"] == "claude"
    assert body["modelVersion"] == "claude-sonnet-5-5"
    assert body["answers"][0]["answer"] == "yes"
    assert body["answers"][0]["page"] == 1


def test_a_refusal_by_claude_is_unsure_and_still_names_the_model() -> None:
    app = create_app(Settings(ai_provider="fake"))
    app.state.provider = claude_answering("refusal", "")
    with TestClient(app) as client:
        body = send(client, id_card(), QUESTIONS).json()

    assert body["model"] == "claude-sonnet-5-5"
    assert body["modelVersion"] == "unknown"
    assert body["answers"][0] == {
        "id": "id-card-front",
        "answer": "unsure",
        "reason": "unusable-answer",
        "detail": "The model declined the document.",
    }
