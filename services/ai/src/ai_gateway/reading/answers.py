"""The prompt a model gets, and the JSON taken back out of its answer.

The prompt asks for one JSON object, a key per field. Local models won't be held to a schema
through Ollama (ADR 0035), so the answer is taken from the text and every entry is checked here
and in `fields.check`: nothing a model writes reaches the caller unchecked.
"""

import json
from collections.abc import Sequence

from ai_gateway.reading.fields import (
    ChoiceField,
    DateField,
    DoesNotFitError,
    FieldNotRead,
    FieldRead,
    FieldResult,
    FieldToRead,
    NumberField,
    TextField,
    YesNoField,
    check,
)

MAX_EVIDENCE = 500


class UnusableAnswerError(Exception):
    """The model's answer holds no JSON object. The message says what was wrong, not the text."""


def prompt(fields: Sequence[FieldToRead], pages: int) -> str:
    lines = [
        f"The image{'s are the pages' if pages > 1 else ' is the page'} of one document, most "
        "likely in Romanian. Read the fields below from it.",
        "",
        "Answer with one JSON object and nothing else. It has a key for every field id below, "
        "each holding an object:",
        '- "value": the value as printed, converted as the field says; null if it isn\'t there.',
        '- "evidence": the exact text on the page you read the value from, copied as printed.',
        '- "page": the number of the page it is on, counting from 1.',
        '- "reason": only when "value" is null: "not-found" if the document doesn\'t show it, '
        '"unclear" if it does but you can\'t read it with confidence.',
        'Never guess. A value you are unsure of is null, with the reason "unclear".',
        "",
        "Fields:",
    ]
    lines += [f"- {field.id}: {field.label}{_hint(field)}" for field in fields]
    return "\n".join(lines)


def _hint(field: FieldToRead) -> str:
    match field:
        case DateField():
            return " (a date: answer as YYYY-MM-DD)"
        case NumberField():
            return " (a number: answer a JSON number, without units or thousands separators)"
        case YesNoField():
            return " (answer true or false)"
        case ChoiceField():
            return " (one of: " + ", ".join(option.value for option in field.options) + ")"
        case TextField() if field.pattern:
            return f" (text matching {field.pattern})"
        case _:
            return " (text)"


def parse(text: str) -> dict[str, object]:
    """The JSON object in a model's answer, with or without a ```json fence around it."""
    start, end = text.find("{"), text.rfind("}")
    if start < 0 or end < start:
        raise UnusableAnswerError("The answer holds no JSON object.")
    try:
        answer = json.loads(text[start : end + 1])
    except json.JSONDecodeError as error:
        raise UnusableAnswerError("The answer's JSON can't be parsed.") from error
    if not isinstance(answer, dict):
        raise UnusableAnswerError("The answer's JSON isn't an object.")
    return answer


def results(
    fields: Sequence[FieldToRead], answer: dict[str, object], pages: int
) -> list[FieldResult]:
    """One result per field asked for, in the same order, each checked."""
    return [_result(field, answer.get(field.id), pages) for field in fields]


def _result(field: FieldToRead, entry: object, pages: int) -> FieldResult:
    if not isinstance(entry, dict):
        return FieldNotRead(id=field.id, reason="not-found", detail="The model didn't answer it.")
    raw = entry.get("value")
    if raw is None or raw == "":
        reason = "unclear" if entry.get("reason") == "unclear" else "not-found"
        return FieldNotRead(id=field.id, reason=reason)
    try:
        value = check(field, raw)
    except DoesNotFitError as error:
        return FieldNotRead(id=field.id, reason="does-not-fit", detail=str(error))
    evidence = entry.get("evidence")
    if not isinstance(evidence, str) or not evidence.strip():
        return FieldNotRead(id=field.id, reason="unclear", detail="No evidence was given.")
    page = entry.get("page")
    if pages == 1 and page is None:
        page = 1
    if isinstance(page, bool) or not isinstance(page, int) or not 1 <= page <= pages:
        return FieldNotRead(
            id=field.id, reason="unclear", detail="No page, or not one of the document's."
        )
    return FieldRead(id=field.id, value=value, evidence=evidence.strip()[:MAX_EVIDENCE], page=page)
