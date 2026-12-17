"""`pnpm documents:make`: writes each case's documents and the values printed on them.

    python -m synthetic_documents --out DIR [--seed N] [--today YYYY-MM-DD] [--case NAME ...]

Each case gets a folder: id-card.jpg, sale-contract.pdf, tax-certificate.pdf and values.json.
The same seed and day always make the same files.
"""

import argparse
import json
import random
import sys
from datetime import date, datetime
from pathlib import Path
from zoneinfo import ZoneInfo

from synthetic_documents import draw
from synthetic_documents.cases import NAMES, Case, make

FILES = {
    "id-card": "id-card.jpg",
    "sale-contract": "sale-contract.pdf",
    "tax-certificate": "tax-certificate.pdf",
}


def write(case: Case, folder: Path, *, seed: int, today: date) -> None:
    """Writes one case's three documents and its values.json into `folder`."""
    folder.mkdir(parents=True, exist_ok=True)
    rng = random.Random(f"{seed}:{case.name}:drawing")
    draw.id_card(case, rng).save(folder / FILES["id-card"], "JPEG", quality=88)
    draw.save_pdf(draw.sale_contract(case, rng), folder / FILES["sale-contract"], today)
    draw.save_pdf(draw.tax_certificate(case, rng), folder / FILES["tax-certificate"], today)
    values = {
        "case": case.name,
        "description": case.description,
        "expected": list(case.expected),
        "seed": seed,
        "today": today.isoformat(),
        "form": case.form(),
        "documents": {
            document: {"file": FILES[document], "fields": fields}
            for document, fields in case.documents().items()
        },
    }
    (folder / "values.json").write_text(json.dumps(values, ensure_ascii=False, indent=2) + "\n")


def main(argv: list[str] | None = None) -> None:
    parser = argparse.ArgumentParser(prog="synthetic_documents", description=__doc__.split("\n")[0])
    parser.add_argument("--out", type=Path, required=True, help="the folder to write into")
    parser.add_argument("--seed", type=int, default=1)
    parser.add_argument(
        "--today",
        type=date.fromisoformat,
        help="the day the documents are made for (default: today in Bucharest)",
    )
    parser.add_argument("--case", choices=NAMES, action="append", help="only these cases")
    args = parser.parse_args(argv)
    today: date = args.today or datetime.now(ZoneInfo("Europe/Bucharest")).date()
    seed: int = args.seed
    out: Path = args.out
    for name in args.case or NAMES:
        write(make(name, seed=seed, today=today), out / name, seed=seed, today=today)
        sys.stdout.write(f"{out / name}\n")


if __name__ == "__main__":
    main()
