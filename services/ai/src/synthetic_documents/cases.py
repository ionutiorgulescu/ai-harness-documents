"""The car sale's cases: one that should be accepted, and others wrong in one way each.

A case says what each document shows, what the applicant typed in the form, and which outcomes
the car sale's rules (case-types/car-sale/2.yaml) should reach. Dates count back from `today`, so
the 30-day rules keep their meaning whenever the documents are made.
"""

import random
from collections.abc import Callable
from dataclasses import dataclass, replace
from datetime import date, timedelta
from decimal import Decimal

from synthetic_documents.people import (
    CARS,
    Person,
    person,
    plate,
    vin,
    without_diacritics,
)

type Value = str | int | float


@dataclass(frozen=True)
class Sale:
    seller: Person
    buyer: Person
    make: str
    model: str
    year: int
    vin: str
    plate: str
    price: int  # the price the applicant typed in the form
    sold_on: date


@dataclass(frozen=True)
class Contract:
    seller_name: str  # as written on the contract
    price: int  # as written on the contract
    signed_on: date


@dataclass(frozen=True)
class Certificate:
    holder: Person
    issued_on: date
    transport_tax: Decimal
    fines: Decimal
    number: str

    @property
    def debt(self) -> Decimal:
        return self.transport_tax + self.fines


@dataclass(frozen=True)
class Case:
    name: str
    description: str
    expected: tuple[str, ...]  # the outcomes the rules may reach: accept, reject, admin
    sale: Sale
    contract: Contract
    certificate: Certificate
    blurry_id: bool = False

    def form(self) -> dict[str, Value]:
        return {
            "vin": self.sale.vin,
            "plate": self.sale.plate,
            "sold-on": self.sale.sold_on.isoformat(),
            "price": self.sale.price,
        }

    def documents(self) -> dict[str, dict[str, Value]]:
        """What each document shows, by the field ids version 2 of the car sale reads."""
        seller = self.sale.seller
        return {
            "id-card": {
                "full-name": seller.full_name,
                "cnp": seller.cnp,
                "series": seller.series,
                "number": seller.number,
                "valid-until": seller.valid_until.isoformat(),
            },
            "sale-contract": {
                "seller-name": self.contract.seller_name,
                "seller-cnp": seller.cnp,
                "buyer-name": self.sale.buyer.full_name,
                "vin": self.sale.vin,
                "price": self.contract.price,
                "signed-on": self.contract.signed_on.isoformat(),
            },
            "tax-certificate": {
                "holder-name": self.certificate.holder.full_name,
                "holder-cnp": self.certificate.holder.cnp,
                "issued-on": self.certificate.issued_on.isoformat(),
                "local-debt": float(self.certificate.debt),
            },
        }


def _good(rng: random.Random, today: date) -> Case:
    seller = person(rng, today)
    buyer = person(rng, today)
    make, model = rng.choice(CARS)
    sold_on = today - timedelta(days=rng.randint(3, 20))
    price = rng.randrange(3000, 60000, 50)
    sale = Sale(
        seller=seller,
        buyer=buyer,
        make=make,
        model=model,
        year=rng.randint(2008, 2024),
        vin=vin(rng),
        plate=plate(rng, seller.county),
        price=price,
        sold_on=sold_on,
    )
    return Case(
        name="good",
        description="Everything agrees.",
        expected=("accept",),
        sale=sale,
        contract=Contract(seller_name=seller.full_name, price=price, signed_on=sold_on),
        certificate=Certificate(
            holder=seller,
            issued_on=sold_on - timedelta(days=rng.randint(1, 20)),
            transport_tax=Decimal("0.00"),
            fines=Decimal("0.00"),
            number=f"{rng.randint(1000, 99999)}",
        ),
    )


def _price_differs(case: Case, rng: random.Random, _today: date) -> Case:
    price = case.sale.price + rng.randrange(500, 5000, 100)
    return replace(case, contract=replace(case.contract, price=price))


def _id_expired(case: Case, rng: random.Random, today: date) -> Case:
    valid_until = today - timedelta(days=rng.randint(10, 200))
    seller = replace(case.sale.seller, valid_until=valid_until)
    seller = replace(seller, issued_on=valid_until.replace(year=valid_until.year - 10))
    return _with_seller(case, seller)


def _local_debt(case: Case, rng: random.Random, _today: date) -> Case:
    tax = Decimal(rng.randrange(5000, 60000)) / 100
    return replace(case, certificate=replace(case.certificate, transport_tax=tax))


def _certificate_other_person(case: Case, rng: random.Random, today: date) -> Case:
    return replace(case, certificate=replace(case.certificate, holder=person(rng, today)))


def _old_certificate(case: Case, rng: random.Random, _today: date) -> Case:
    issued_on = case.sale.sold_on - timedelta(days=rng.randint(45, 80))
    return replace(case, certificate=replace(case.certificate, issued_on=issued_on))


def _late_filing(case: Case, rng: random.Random, today: date) -> Case:
    sold_on = today - timedelta(days=rng.randint(40, 70))
    return replace(
        case,
        sale=replace(case.sale, sold_on=sold_on),
        contract=replace(case.contract, signed_on=sold_on),
        certificate=replace(case.certificate, issued_on=sold_on - timedelta(days=5)),
    )


def _names_reordered(case: Case, _rng: random.Random, _today: date) -> Case:
    seller = case.sale.seller
    written = f"{seller.surname.upper()} {' '.join(seller.given)}"
    return replace(case, contract=replace(case.contract, seller_name=written))


def _no_diacritics(case: Case, _rng: random.Random, _today: date) -> Case:
    # A seller whose name has diacritics, written without them on the contract.
    given = ("Ștefan",) if case.sale.seller.male else ("Mădălina",)
    seller = replace(case.sale.seller, given=given, surname="Țurcanu")
    case = _with_seller(case, seller)
    return replace(
        case,
        contract=replace(case.contract, seller_name=without_diacritics(seller.full_name)),
    )


def _blurry_id(case: Case, _rng: random.Random, _today: date) -> Case:
    return replace(case, blurry_id=True)


def _with_seller(case: Case, seller: Person) -> Case:
    """The same seller everywhere they appear: the ID card, the contract and the certificate."""
    return replace(
        case,
        sale=replace(case.sale, seller=seller),
        contract=replace(case.contract, seller_name=seller.full_name),
        certificate=replace(case.certificate, holder=seller),
    )


type Change = Callable[[Case, random.Random, date], Case]

# name: (description, the outcomes the rules may reach, how it differs from a good case)
VARIANTS: dict[str, tuple[str, tuple[str, ...], Change]] = {
    "price-differs": (
        "The contract's price isn't the one in the form.",
        ("reject",),
        _price_differs,
    ),
    "id-expired": ("The identity card has expired.", ("reject",), _id_expired),
    "local-debt": ("The certificate shows local taxes owed.", ("reject",), _local_debt),
    "certificate-other-person": (
        "The certificate is someone else's.",
        ("reject",),
        _certificate_other_person,
    ),
    "old-certificate": (
        "The certificate was issued more than 30 days before the sale.",
        ("admin",),
        _old_certificate,
    ),
    "late-filing": ("The sale was more than 30 days ago.", ("admin",), _late_filing),
    "names-reordered": (
        "The contract writes the seller's surname first: the same words in another order.",
        ("accept",),
        _names_reordered,
    ),
    "no-diacritics": (
        "The contract writes the seller's name without diacritics, which still matches.",
        ("accept",),
        _no_diacritics,
    ),
    "blurry-id": (
        "The identity card is a tilted, blurred photo; its values are right.",
        ("accept", "admin"),
        _blurry_id,
    ),
}

NAMES = ("good", *VARIANTS)


def make(name: str, *, seed: int, today: date) -> Case:
    """One case. The same name, seed and day always give the same case."""
    if name not in NAMES:
        raise ValueError(f"no case named {name!r} (there are: {', '.join(NAMES)})")
    rng = random.Random(f"{seed}:{name}")
    case = _good(rng, today)
    if name == "good":
        return case
    description, expected, change = VARIANTS[name]
    changed = change(case, rng, today)
    return replace(changed, name=name, description=description, expected=expected)
