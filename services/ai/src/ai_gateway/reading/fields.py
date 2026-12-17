"""What to read and what was read: the fields of the contract's `/read`, and checking a value.

A model's raw value is never passed on as it is: `check` turns it into the field's own kind of
value (a date as YYYY-MM-DD, a number as a number) and tests it against the field's limits. What
doesn't fit is "not read (does-not-fit)", and the reason never repeats the value: values are
personal data.
"""

import re
from datetime import date
from typing import Annotated, Literal

from pydantic import BaseModel, ConfigDict, Field

FieldId = Annotated[str, Field(pattern=r"^[a-z][a-z0-9]*(-[a-z0-9]+)*$", max_length=50)]
Label = Annotated[str, Field(min_length=1, max_length=120)]


class _Field(BaseModel):
    model_config = ConfigDict(frozen=True, extra="forbid")
    id: FieldId
    label: Label


class TextField(_Field):
    type: Literal["text"]
    minLength: int | None = Field(default=None, ge=1)  # noqa: N815 - the contract's name
    maxLength: int | None = Field(default=None, ge=1, le=5000)  # noqa: N815
    pattern: str | None = Field(default=None, min_length=1)


class NumberField(_Field):
    type: Literal["number"]
    min: float | None = None
    max: float | None = None
    integer: bool = False
    unit: str | None = Field(default=None, min_length=1, max_length=10)


class DateField(_Field):
    type: Literal["date"]
    min: date | None = None
    max: date | None = None


class Option(BaseModel):
    model_config = ConfigDict(frozen=True, extra="forbid")
    value: FieldId
    label: Label


class ChoiceField(_Field):
    type: Literal["choice"]
    options: list[Option] = Field(min_length=2)


class YesNoField(_Field):
    type: Literal["yes-no"]


class EmailField(_Field):
    type: Literal["email"]


FieldToRead = Annotated[
    TextField | NumberField | DateField | ChoiceField | YesNoField | EmailField,
    Field(discriminator="type"),
]

type Value = str | int | float | bool


class FieldRead(BaseModel):
    model_config = ConfigDict(frozen=True)
    id: str
    status: Literal["read"] = "read"
    value: Value
    evidence: str
    page: int


Reason = Literal["not-found", "unclear", "does-not-fit"]


class FieldNotRead(BaseModel):
    model_config = ConfigDict(frozen=True)
    id: str
    status: Literal["not-read"] = "not-read"
    reason: Reason
    detail: str | None = None


type FieldResult = FieldRead | FieldNotRead


class DoesNotFitError(Exception):
    """The value read doesn't fit its field. The message says why, without the value."""


_EMAIL = re.compile(r"^[^@\s]+@[^@\s]+\.[^@\s]+$")
_RO_DATE = re.compile(r"^(\d{1,2})[./-](\d{1,2})[./-](\d{4})$")
_YES = {"yes", "da", "true"}
_NO = {"no", "nu", "false"}


def check(field: FieldToRead, raw: object) -> Value:
    """The value as its field's kind, within its limits. Raises DoesNotFitError otherwise."""
    match field:
        case TextField():
            return _text(field, raw)
        case NumberField():
            return _number(field, raw)
        case DateField():
            return _date(field, raw).isoformat()
        case ChoiceField():
            return _choice(field, raw)
        case YesNoField():
            return _yes_no(raw)
        case EmailField():
            text = _as_text(raw)
            if not _EMAIL.match(text):
                raise DoesNotFitError("Not an email address.")
            return text


def _as_text(raw: object) -> str:
    if isinstance(raw, bool) or not isinstance(raw, str | int | float):
        raise DoesNotFitError("Not text.")
    return str(raw).strip()


def _text(field: TextField, raw: object) -> str:
    text = _as_text(raw)
    if not text:
        raise DoesNotFitError("Empty.")
    if field.minLength is not None and len(text) < field.minLength:
        raise DoesNotFitError(f"Shorter than {field.minLength} characters.")
    if field.maxLength is not None and len(text) > field.maxLength:
        raise DoesNotFitError(f"Longer than {field.maxLength} characters.")
    if field.pattern is not None:
        try:
            matches = re.fullmatch(field.pattern, text) is not None
        except re.error as error:
            raise DoesNotFitError(
                "The field's pattern isn't a usable regular expression."
            ) from error
        if not matches:
            raise DoesNotFitError("Doesn't match the field's pattern.")
    return text


def _number(field: NumberField, raw: object) -> int | float:
    if isinstance(raw, bool):
        raise DoesNotFitError("Not a number.")
    if isinstance(raw, int | float):
        number = float(raw)
    elif isinstance(raw, str):
        number = _parse_number(raw)
    else:
        raise DoesNotFitError("Not a number.")
    if field.integer and not number.is_integer():
        raise DoesNotFitError("Not a whole number.")
    if field.min is not None and number < field.min:
        raise DoesNotFitError(f"Less than {field.min:g}.")
    if field.max is not None and number > field.max:
        raise DoesNotFitError(f"More than {field.max:g}.")
    return int(number) if number.is_integer() else number


def _parse_number(text: str) -> float:
    """'36.300 lei' -> 36300, '389,37' -> 389.37: Romanian separators, and plain ones."""
    digits = re.sub(r"[^\d.,-]", "", text)
    if "," in digits:
        digits = digits.replace(".", "").replace(",", ".")
    elif re.fullmatch(r"-?\d{1,3}(\.\d{3})+", digits):
        digits = digits.replace(".", "")
    try:
        return float(digits)
    except ValueError as error:
        raise DoesNotFitError("Not a number.") from error


def _date(field: DateField, raw: object) -> date:
    text = _as_text(raw)
    try:
        if found := _RO_DATE.match(text):
            day, month, year = (int(part) for part in found.groups())
            value = date(year, month, day)
        else:
            value = date.fromisoformat(text)
    except ValueError as error:
        raise DoesNotFitError("Not a date.") from error
    if field.min is not None and value < field.min:
        raise DoesNotFitError(f"Before {field.min.isoformat()}.")
    if field.max is not None and value > field.max:
        raise DoesNotFitError(f"After {field.max.isoformat()}.")
    return value


def _choice(field: ChoiceField, raw: object) -> str:
    text = _as_text(raw).casefold()
    for option in field.options:
        if text in (option.value.casefold(), option.label.casefold()):
            return option.value
    raise DoesNotFitError("None of the field's options.")


def _yes_no(raw: object) -> bool:
    if isinstance(raw, bool):
        return raw
    text = _as_text(raw).casefold()
    if text in _YES:
        return True
    if text in _NO:
        return False
    raise DoesNotFitError("Neither yes nor no.")
