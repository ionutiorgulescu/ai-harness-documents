"""Made-up people, cars and places, with identifiers that pass their own checks."""

import random
import unicodedata
from dataclasses import dataclass
from datetime import date, timedelta

GIVEN_MALE = ("Andrei", "Mihai", "Ștefan", "Ion", "Alexandru", "Bogdan", "Cătălin", "Radu", "Tudor")
GIVEN_FEMALE = ("Ana", "Maria", "Ioana", "Elena", "Andreea", "Cristina", "Mădălina", "Raluca")
SURNAMES = (
    "Popescu",
    "Ionescu",
    "Dumitrescu",
    "Stoica",
    "Gheorghiu",
    "Munteanu",
    "Constantinescu",
    "Șerban",
    "Țurcanu",
    "Năstase",
    "Bălan",
    "Popescu-Șerban",
)
STREETS = ("Str. Florilor", "Bd. Unirii", "Str. Lalelelor", "Calea Victoriei", "Str. Morii")
CARS = (
    ("Dacia", "Logan"),
    ("Dacia", "Duster"),
    ("Volkswagen", "Golf"),
    ("Skoda", "Octavia"),
    ("Ford", "Focus"),
    ("Renault", "Clio"),
)
# Letters a VIN may hold: no I, O or Q.
VIN_LETTERS = "ABCDEFGHJKLMNPRSTUVWXYZ0123456789"
CNP_WEIGHTS = "279146358279"


@dataclass(frozen=True)
class County:
    name: str
    code: str  # the two digits in a CNP
    series: str  # the two letters of an identity card's series, made up per county
    plate: str  # the letters that start a number plate
    town: str


COUNTIES = (
    County("Cluj", "12", "CJ", "CJ", "Cluj-Napoca"),
    County("Iași", "22", "IS", "IS", "Iași"),
    County("Timiș", "35", "TM", "TM", "Timișoara"),
    County("Brașov", "08", "BV", "BV", "Brașov"),
    County("Sibiu", "32", "SB", "SB", "Sibiu"),
    County("București", "40", "RD", "B", "București"),
)


@dataclass(frozen=True)
class Person:
    given: tuple[str, ...]
    surname: str
    male: bool
    born: date
    county: County
    cnp: str
    series: str
    number: str
    issued_on: date
    valid_until: date
    address: str

    @property
    def full_name(self) -> str:
        """Given names, then the surname, as the truth for every name field."""
        return f"{' '.join(self.given)} {self.surname}"


def cnp(*, male: bool, born: date, county_code: str, serial: int) -> str:
    """A personal numeric code: sex and century, date of birth, county, serial, check digit."""
    first = (1 if male else 2) if born.year < 2000 else (5 if male else 6)
    body = f"{first}{born:%y%m%d}{county_code}{serial:03d}"
    remainder = sum(int(d) * int(w) for d, w in zip(body, CNP_WEIGHTS, strict=True)) % 11
    return body + str(1 if remainder == 10 else remainder)


def without_diacritics(text: str) -> str:
    """'Șerban' -> 'Serban', as people often type it."""
    return "".join(c for c in unicodedata.normalize("NFD", text) if not unicodedata.combining(c))


def person(rng: random.Random, today: date) -> Person:
    male = rng.random() < 0.5
    given_names = GIVEN_MALE if male else GIVEN_FEMALE
    given = tuple(rng.sample(given_names, rng.choice((1, 1, 2))))
    county = rng.choice(COUNTIES)
    born = date(rng.randint(1955, 2003), rng.randint(1, 12), rng.randint(1, 28))
    issued_on = today - timedelta(days=rng.randint(60, 9 * 365))
    return Person(
        given=given,
        surname=rng.choice(SURNAMES),
        male=male,
        born=born,
        county=county,
        cnp=cnp(male=male, born=born, county_code=county.code, serial=rng.randint(1, 999)),
        series=county.series,
        number=f"{rng.randint(100000, 999999)}",
        issued_on=issued_on,
        valid_until=issued_on.replace(year=issued_on.year + 10),
        address=f"{rng.choice(STREETS)} nr. {rng.randint(1, 120)}, {county.town}",
    )


def vin(rng: random.Random) -> str:
    return "".join(rng.choice(VIN_LETTERS) for _ in range(17))


def plate(rng: random.Random, county: County) -> str:
    digits = rng.randint(100, 999) if len(county.plate) == 1 else rng.randint(1, 99)
    letters = "".join(rng.choice("ABCDEFGHJKLMNPRSTUVWXYZ") for _ in range(3))
    return f"{county.plate} {digits:02d} {letters}"
