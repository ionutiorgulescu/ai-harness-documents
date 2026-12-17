"""A model's answer: the JSON taken out of it, and every value checked against its field."""

from datetime import date

import pytest
from pydantic import TypeAdapter

from ai_gateway.reading.answers import UnusableAnswerError, parse, prompt, results
from ai_gateway.reading.fields import DateField, FieldNotRead, FieldRead, FieldToRead

FIELDS: list[FieldToRead] = TypeAdapter(list[FieldToRead]).validate_python(
    [
        {"id": "cnp", "label": "CNP", "type": "text", "pattern": "^[1-9][0-9]{12}$"},
        {"id": "price", "label": "Price", "type": "number", "integer": True, "min": 1},
        {"id": "debt", "label": "Debt", "type": "number", "min": 0},
        {"id": "signed-on", "label": "Signed on", "type": "date", "max": "2026-12-17"},
        {
            "id": "fuel",
            "label": "Fuel",
            "type": "choice",
            "options": [
                {"value": "petrol", "label": "Benzină"},
                {"value": "diesel", "label": "Motorină"},
            ],
        },
        {"id": "signed", "label": "Signed by both", "type": "yes-no"},
        {"id": "email", "label": "Email", "type": "email"},
    ]
)
BY_ID = {field.id: field for field in FIELDS}


def one(field_id: str, entry: object, pages: int = 1) -> FieldRead | FieldNotRead:
    return results([BY_ID[field_id]], {field_id: entry}, pages)[0]


def read(field_id: str, value: object) -> object:
    result = one(field_id, {"value": value, "evidence": "as printed", "page": 1})
    assert isinstance(result, FieldRead), result
    return result.value


def not_read(field_id: str, value: object) -> FieldNotRead:
    result = one(field_id, {"value": value, "evidence": "as printed", "page": 1})
    assert isinstance(result, FieldNotRead), result
    return result


def test_the_json_is_found_inside_a_fence_or_prose() -> None:
    assert parse('```json\n{"cnp": {"value": null}}\n```') == {"cnp": {"value": None}}
    assert parse('Here it is: {"a": 1} hope it helps') == {"a": 1}
    for text in ("no json at all", "{broken", "[1, 2]"):
        with pytest.raises(UnusableAnswerError):
            parse(text)


def test_values_become_their_fields_kind() -> None:
    assert read("cnp", " 1900101400012 ") == "1900101400012"
    assert read("price", "36.300 lei") == 36300
    assert read("price", 25000) == 25000
    assert read("debt", "389,37") == 389.37
    assert read("debt", "1.250,50 lei") == 1250.5
    assert read("signed-on", "30.11.2026") == "2026-11-30"
    assert read("signed-on", "2026-11-30") == "2026-11-30"
    assert read("fuel", "Motorină") == "diesel"
    assert read("signed", "da") is True
    assert read("signed", False) is False
    assert read("email", "ana@example.test") == "ana@example.test"


def test_a_value_that_does_not_fit_is_not_read_and_not_repeated() -> None:
    cases = {
        "cnp": "1900 1014 00012",
        "price": "12.5",
        "debt": -3,
        "signed-on": "2027-01-01",
        "fuel": "electric",
        "signed": "maybe",
        "email": "not an address",
    }
    for field_id, value in cases.items():
        result = not_read(field_id, value)
        assert result.reason == "does-not-fit", field_id
        assert str(value) not in (result.detail or ""), "a reason never repeats the value"


def test_missing_evidence_or_page_makes_a_value_unclear() -> None:
    no_evidence = one("cnp", {"value": "1900101400012", "page": 1})
    assert isinstance(no_evidence, FieldNotRead)
    assert no_evidence.reason == "unclear"
    no_page = one("cnp", {"value": "1900101400012", "evidence": "CNP 1900101400012"}, pages=3)
    assert isinstance(no_page, FieldNotRead)
    assert no_page.reason == "unclear"
    beyond = one("cnp", {"value": "1900101400012", "evidence": "x", "page": 4}, pages=3)
    assert isinstance(beyond, FieldNotRead)
    single = one("cnp", {"value": "1900101400012", "evidence": "CNP 1900101400012"})
    assert isinstance(single, FieldRead)
    assert single.page == 1


def test_null_values_say_why() -> None:
    unclear = one("cnp", {"value": None, "reason": "unclear"})
    assert isinstance(unclear, FieldNotRead)
    assert unclear.reason == "unclear"
    missing = one("cnp", {"value": None})
    assert isinstance(missing, FieldNotRead)
    assert missing.reason == "not-found"
    unanswered = results([BY_ID["cnp"]], {}, 1)[0]
    assert isinstance(unanswered, FieldNotRead)
    assert unanswered.reason == "not-found"


def test_the_prompt_names_every_field_and_how_to_answer() -> None:
    text = prompt(FIELDS, 2)
    for field in FIELDS:
        assert f"- {field.id}: {field.label}" in text
    assert "YYYY-MM-DD" in text
    assert "the pages" in text
    assert "Never guess" in text


def test_a_date_limit_is_a_plain_date() -> None:
    field = BY_ID["signed-on"]
    assert isinstance(field, DateField)
    assert field.max == date(2026, 12, 17)
