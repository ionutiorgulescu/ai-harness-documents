"""The synthetic documents: right identifiers, values that fit the car sale, the same each time."""

import json
import re
from datetime import date
from pathlib import Path

import pytest
import yaml

from synthetic_documents.__main__ import main
from synthetic_documents.cases import NAMES, Case, make

TODAY = date(2026, 12, 17)
CAR_SALE = Path(__file__).parents[4] / "case-types" / "car-sale" / "2.yaml"
SEEDS = range(1, 21)


def cnp_is_valid(code: str) -> bool:
    """Written from the CNP's rules, separately from the generator's own code."""
    if not re.fullmatch(r"[1-9]\d{12}", code):
        return False
    total = sum(int(d) * int(w) for d, w in zip(code, "279146358279", strict=False))
    check = total % 11
    if int(code[12]) != (1 if check == 10 else check):
        return False
    century = {"1": 1900, "2": 1900, "5": 2000, "6": 2000}[code[0]]
    date(century + int(code[1:3]), int(code[3:5]), int(code[5:7]))  # raises if not a real day
    return True


def every_case() -> list[Case]:
    return [make(name, seed=seed, today=TODAY) for name in NAMES for seed in SEEDS]


def test_every_cnp_passes_its_check() -> None:
    for case in every_case():
        documents = case.documents()
        for code in (
            documents["id-card"]["cnp"],
            documents["sale-contract"]["seller-cnp"],
            documents["tax-certificate"]["holder-cnp"],
        ):
            assert isinstance(code, str)
            assert cnp_is_valid(code), (case.name, code)


def test_every_value_fits_the_field_that_reads_it() -> None:
    """Checked against the car sale's own file, so the two can't drift apart."""
    car_sale = yaml.safe_load(CAR_SALE.read_text())
    fields = {
        document["id"]: {field["id"]: field for field in document["read"]}
        for document in car_sale["documents"]
    }
    form = {field["id"]: field for field in car_sale["form"]}
    for case in every_case():
        for document, values in case.documents().items():
            assert set(values) == set(fields[document]), document
            for field_id, value in values.items():
                assert fits(fields[document][field_id], value), (case.name, field_id, value)
        for field_id, value in case.form().items():
            assert fits(form[field_id], value), (case.name, field_id, value)


def fits(field: dict[str, object], value: object) -> bool:
    match field["type"]:
        case "text":
            pattern = field.get("pattern")
            return isinstance(value, str) and (
                not isinstance(pattern, str) or re.fullmatch(pattern, value) is not None
            )
        case "number":
            low = field.get("min")
            return isinstance(value, int | float) and (
                not isinstance(low, int | float) or value >= low
            )
        case "date":
            if not isinstance(value, str):
                return False
            day = date.fromisoformat(value)
            return field.get("max") != "today" or day <= TODAY
        case _:
            return False


def test_each_case_is_wrong_in_the_way_it_says() -> None:
    for seed in SEEDS:
        cases = {name: make(name, seed=seed, today=TODAY) for name in NAMES}
        values = {name: case.documents() for name, case in cases.items()}
        good = values["good"]
        assert good["sale-contract"]["price"] == cases["good"].form()["price"]
        assert good["tax-certificate"]["holder-cnp"] == good["id-card"]["cnp"]
        assert good["tax-certificate"]["local-debt"] == 0

        price = values["price-differs"]["sale-contract"]["price"]
        assert price != cases["price-differs"].form()["price"]
        assert str(values["id-expired"]["id-card"]["valid-until"]) < TODAY.isoformat()
        assert float(values["local-debt"]["tax-certificate"]["local-debt"]) > 0
        other = values["certificate-other-person"]
        assert other["tax-certificate"]["holder-cnp"] != other["id-card"]["cnp"]

        old = cases["old-certificate"]
        assert (old.sale.sold_on - old.certificate.issued_on).days > 30
        late = cases["late-filing"]
        assert (TODAY - late.sale.sold_on).days > 30
        assert (late.sale.sold_on - late.certificate.issued_on).days <= 30

        reordered = values["names-reordered"]
        assert reordered["sale-contract"]["seller-name"] != reordered["id-card"]["full-name"]
        assert sorted(str(reordered["sale-contract"]["seller-name"]).lower().split()) == sorted(
            str(reordered["id-card"]["full-name"]).lower().split()
        )
        plain = values["no-diacritics"]
        assert str(plain["sale-contract"]["seller-name"]).isascii()
        assert not str(plain["id-card"]["full-name"]).isascii()
        assert cases["blurry-id"].blurry_id


def test_the_same_seed_and_day_make_the_same_files(tmp_path: Path) -> None:
    for folder in ("first", "second"):
        main(["--out", str(tmp_path / folder), "--seed", "7", "--today", "2026-12-17"])
    first = sorted(p.relative_to(tmp_path / "first") for p in (tmp_path / "first").rglob("*.*"))
    assert len(first) == 4 * len(NAMES)
    for path in first:
        assert (tmp_path / "first" / path).read_bytes() == (tmp_path / "second" / path).read_bytes()


def test_files_are_what_their_names_say(tmp_path: Path) -> None:
    main(["--out", str(tmp_path), "--today", "2026-12-17", "--case", "good"])
    folder = tmp_path / "good"
    assert (folder / "id-card.jpg").read_bytes()[:3] == b"\xff\xd8\xff"
    for name in ("sale-contract.pdf", "tax-certificate.pdf"):
        pdf = (folder / name).read_bytes()
        assert pdf.startswith(b"%PDF-")
        assert pdf.count(b"/Type /Page\n") + pdf.count(b"/Type /Page ") >= 1
    values = json.loads((folder / "values.json").read_text())
    assert values["case"] == "good"
    assert values["documents"]["sale-contract"]["file"] == "sale-contract.pdf"


def test_another_seed_makes_other_people() -> None:
    one = make("good", seed=1, today=TODAY).documents()["id-card"]["cnp"]
    two = make("good", seed=2, today=TODAY).documents()["id-card"]["cnp"]
    assert one != two


def test_an_unknown_case_is_refused() -> None:
    with pytest.raises(ValueError, match="no case named 'stolen-car'"):
        make("stolen-car", seed=1, today=TODAY)
