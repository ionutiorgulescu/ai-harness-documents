"""`POST /read` over HTTP, with the fake provider in place of a model."""

import io
import json
import random
from collections.abc import Iterator, Sequence
from datetime import date

import anthropic
import httpx2
import pytest
from fastapi.testclient import TestClient
from PIL import Image

from ai_gateway.app import create_app
from ai_gateway.config import Settings
from ai_gateway.reading.answers import UnusableAnswerError
from ai_gateway.reading.providers import (
    Claude,
    Fake,
    ProviderTooSlowError,
    ProviderUnavailableError,
)
from synthetic_documents import draw
from synthetic_documents.cases import make
from tests.support import LogLines

CASE = make("good", seed=1, today=date(2026, 12, 17))
TRUTH = CASE.documents()["id-card"]
ID_FIELDS: list[dict[str, object]] = [
    {"id": "full-name", "label": "Full name", "type": "text", "maxLength": 100},
    {"id": "cnp", "label": "CNP", "type": "text", "pattern": "^[1-9][0-9]{12}$"},
    {"id": "series", "label": "Series", "type": "text", "pattern": "^[A-Z]{2}$"},
    {"id": "number", "label": "Number", "type": "text", "pattern": "^[0-9]{6}$"},
    {"id": "valid-until", "label": "Valid until", "type": "date"},
]


def id_card() -> bytes:
    out = io.BytesIO()
    draw.id_card(CASE, random.Random(1)).save(out, "JPEG")
    return out.getvalue()


@pytest.fixture
def fake() -> Fake:
    return Fake(TRUTH)


@pytest.fixture
def client_with(fake: Fake) -> Iterator[TestClient]:
    app = create_app(Settings(ai_provider="fake"))
    app.state.provider = fake
    with TestClient(app) as client:
        yield client


def send(client: TestClient, content: bytes, fields: Sequence[object]) -> httpx2.Response:
    return client.post(
        "/read",
        files=[("file", ("upload", content, "application/octet-stream"))]
        + [("fields", (None, json.dumps(field), "application/json")) for field in fields],
    )


def test_every_field_comes_back_read_in_the_order_asked(
    client_with: TestClient, fake: Fake
) -> None:
    response = send(client_with, id_card(), ID_FIELDS)

    assert response.status_code == 200
    body = response.json()
    assert body["provider"] == "fake"
    assert body["model"] == "fake"
    assert body["pages"] == 1
    assert body["durationMs"] >= 0
    assert [field["id"] for field in body["fields"]] == [field["id"] for field in ID_FIELDS]
    assert {field["id"]: field["value"] for field in body["fields"]} == TRUTH
    assert all(field["status"] == "read" and field["page"] == 1 for field in body["fields"])
    # The provider got one page image and every field.
    assert len(fake.questions) == 1
    assert len(fake.questions[0].images) == 1
    assert [field.id for field in fake.questions[0].fields] == [f["id"] for f in ID_FIELDS]


def test_a_field_the_model_doesnt_find_is_not_read(client_with: TestClient) -> None:
    fields = [*ID_FIELDS, {"id": "photo-date", "label": "Date of the photo", "type": "date"}]
    body = send(client_with, id_card(), fields).json()
    assert body["fields"][-1] == {"id": "photo-date", "status": "not-read", "reason": "not-found"}


def test_a_repeated_id_is_asked_once_and_answered_twice(
    client_with: TestClient, fake: Fake
) -> None:
    body = send(client_with, id_card(), [ID_FIELDS[1], ID_FIELDS[1]]).json()
    assert [field["id"] for field in body["fields"]] == ["cnp", "cnp"]
    assert [field.id for field in fake.questions[0].fields] == ["cnp"]


def test_bad_requests_are_problems(client_with: TestClient) -> None:
    cases = [
        (send(client_with, id_card(), [{"id": "x", "type": "text"}]), 400),
        (send(client_with, id_card(), [{"id": "x", "label": "X", "type": "colour"}]), 400),
        (send(client_with, id_card(), []), 400),
        (send(client_with, id_card(), [ID_FIELDS[0]] * 51), 400),
        (send(client_with, b"plain text, not a document", ID_FIELDS), 415),
        (send(client_with, b"%PDF-1.7 broken", ID_FIELDS), 422),
    ]
    for response, status in cases:
        assert response.status_code == status, response.text
        assert response.headers["content-type"] == "application/problem+json"
        assert response.json()["status"] == status


def test_a_file_over_25_mb_is_413(client_with: TestClient) -> None:
    sheet = Image.new("RGB", (10, 10))
    out = io.BytesIO()
    sheet.save(out, "PNG")
    huge = out.getvalue() + b"\0" * (25 * 1024 * 1024)
    assert send(client_with, huge, ID_FIELDS).status_code == 413


@pytest.mark.parametrize(
    ("error", "status"),
    [
        (ProviderUnavailableError("Ollama did not answer at its address."), 503),
        (ProviderTooSlowError(), 504),
        (UnusableAnswerError("The answer holds no JSON object."), 502),
    ],
)
def test_provider_failures_are_worth_retrying(error: Exception, status: int) -> None:
    app = create_app(Settings(ai_provider="fake"))
    app.state.provider = Fake(error=error)
    with TestClient(app) as client:
        response = send(client, id_card(), ID_FIELDS)
    assert response.status_code == status
    assert response.headers["content-type"] == "application/problem+json"


def test_an_answer_without_json_is_502() -> None:
    app = create_app(Settings(ai_provider="fake"))
    app.state.provider = Fake(text="I can't help with that.")
    with TestClient(app) as client:
        assert send(client, id_card(), ID_FIELDS).status_code == 502


def test_values_never_reach_the_logs(client_with: TestClient, json_logs: LogLines) -> None:
    send(client_with, id_card(), ID_FIELDS)

    lines = json_logs()
    read = [line for line in lines if line.get("event") == "document read"]
    assert len(read) == 1
    assert read[0]["read"] == 5
    assert read[0]["not_read"] == 0
    logged = json.dumps(lines, ensure_ascii=False)
    for value in TRUTH.values():
        assert str(value) not in logged


def test_a_reading_by_claude_names_the_model_that_answered() -> None:
    cnp = TRUTH["cnp"]
    answer = {"cnp": {"value": cnp, "evidence": f"CNP {cnp}", "page": 1}}
    message = {
        "id": "msg_test",
        "type": "message",
        "role": "assistant",
        "model": "claude-sonnet-5-5",
        "content": [{"type": "text", "text": json.dumps(answer)}],
        "stop_reason": "end_turn",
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
    app = create_app(Settings(ai_provider="fake"))
    app.state.provider = Claude(sdk, "claude-sonnet-5-5")
    with TestClient(app) as client:
        body = send(client, id_card(), [ID_FIELDS[1]]).json()

    assert body["provider"] == "claude"
    assert body["model"] == "claude-sonnet-5-5"
    assert body["modelVersion"] == "claude-sonnet-5-5"
    assert body["fields"][0]["value"] == cnp
