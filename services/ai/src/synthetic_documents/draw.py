"""Draws a case's documents with Pillow: an ID card photo and two A4 pages saved as scanned PDFs.

The layouts are plain and made up: they don't copy any real card's or form's design. Every
document carries a large SPECIMEN mark and says its data is fictitious.
"""

import random
from datetime import UTC, date, datetime, time
from decimal import Decimal
from importlib.resources import files
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

from synthetic_documents.cases import Case

type Font = ImageFont.FreeTypeFont
type Colour = tuple[int, int, int]

INK: Colour = (25, 30, 40)
GREY: Colour = (95, 105, 120)
PEN: Colour = (20, 40, 140)
A4 = (1240, 1754)  # pixels at 150 dpi
DPI = 150.0
MARGIN = 120


def font(size: int, *, bold: bool = False) -> Font:
    name = "NotoSans-Bold.ttf" if bold else "NotoSans-Regular.ttf"
    path = files("synthetic_documents") / "fonts" / name
    return ImageFont.truetype(str(path), size)


def ro_date(day: date) -> str:
    return day.strftime("%d.%m.%Y")


def ro_money(amount: Decimal | int) -> str:
    """25000 -> '25.000', 312.5 -> '312,50': Romanian separators."""
    if isinstance(amount, int):
        return f"{amount:,}".replace(",", ".")
    whole, cents = f"{amount:,.2f}".split(".")
    return f"{whole.replace(',', '.')},{cents}"


def specimen(image: Image.Image, *, size: int, angle: float) -> Image.Image:
    """A large, faint SPECIMEN across the page, under nothing and over everything."""
    layer = Image.new("RGBA", image.size, (0, 0, 0, 0))
    draw = ImageDraw.Draw(layer)
    mark = font(size, bold=True)
    width = draw.textlength("SPECIMEN", font=mark)
    draw.text(
        ((image.width - width) / 2, (image.height - size) / 2),
        "SPECIMEN",
        font=mark,
        fill=(200, 30, 30, 60),
    )
    layer = layer.rotate(angle, resample=Image.Resampling.BICUBIC)
    return Image.alpha_composite(image.convert("RGBA"), layer).convert("RGB")


def signature(draw: ImageDraw.ImageDraw, rng: random.Random, x: int, y: int) -> None:
    """A made-up scribble standing for a handwritten signature."""
    points = [(x, y)]
    for step in range(1, 14):
        points.append((x + step * 16, y + rng.randint(-22, 22)))
    draw.line(points, fill=PEN, width=3, joint="curve")


def wrap(draw: ImageDraw.ImageDraw, text: str, face: Font, width: int) -> list[str]:
    lines: list[str] = []
    line = ""
    for word in text.split():
        candidate = f"{line} {word}".strip()
        if draw.textlength(candidate, font=face) <= width:
            line = candidate
        else:
            lines.append(line)
            line = word
    if line:
        lines.append(line)
    return lines


class Page:
    """An A4 page, written top to bottom."""

    def __init__(self) -> None:
        self.image = Image.new("RGB", A4, (252, 252, 249))
        self.draw = ImageDraw.Draw(self.image)
        self.y = MARGIN
        self.body = font(25)
        self.strong = font(25, bold=True)

    def centred(self, text: str, size: int, *, bold: bool = True, gap: int = 14) -> None:
        face = font(size, bold=bold)
        width = self.draw.textlength(text, font=face)
        self.draw.text(((A4[0] - width) / 2, self.y), text, font=face, fill=INK)
        self.y += size + gap

    def heading(self, text: str) -> None:
        self.y += 18
        self.draw.text((MARGIN, self.y), text, font=self.strong, fill=INK)
        self.y += 42

    def paragraph(self, text: str) -> None:
        for line in wrap(self.draw, text, self.body, A4[0] - 2 * MARGIN):
            self.draw.text((MARGIN, self.y), line, font=self.body, fill=INK)
            self.y += 38
        self.y += 10

    def row(self, label: str, value: str, *, bold: bool = False) -> None:
        self.draw.text((MARGIN + 20, self.y), label, font=self.body, fill=INK)
        face = self.strong if bold else self.body
        width = self.draw.textlength(value, font=face)
        self.draw.text((A4[0] - MARGIN - 20 - width, self.y), value, font=face, fill=INK)
        self.y += 40

    def footer(self, text: str) -> None:
        small = font(18)
        self.draw.text((MARGIN, A4[1] - MARGIN + 30), text, font=small, fill=GREY)


def id_card(case: Case, rng: random.Random) -> Image.Image:
    """The front of an identity card, as a phone photo of it would show."""
    seller = case.sale.seller
    card = Image.new("RGB", (1284, 810), (233, 240, 245))
    draw = ImageDraw.Draw(card)
    draw.rounded_rectangle((4, 4, 1279, 805), radius=40, outline=(60, 80, 100), width=5)
    draw.text((54, 40), "ROMÂNIA · CARTE DE IDENTITATE", font=font(36, bold=True), fill=INK)
    draw.text((54, 88), "ROUMANIE · IDENTITY CARD · SPECIMEN", font=font(24), fill=GREY)
    # A grey silhouette where a photo would be.
    draw.rectangle((54, 160, 334, 530), fill=(200, 210, 220), outline=(130, 145, 160), width=2)
    draw.ellipse((134, 210, 254, 340), fill=(165, 175, 188))
    draw.rounded_rectangle((104, 350, 284, 530), radius=60, fill=(165, 175, 188))
    label, value = font(22), font(30, bold=True)
    x, y = 390, 160

    def field(name: str, text: str) -> None:
        nonlocal y
        draw.text((x, y), name, font=label, fill=GREY)
        draw.text((x, y + 26), text, font=value, fill=INK)
        y += 78

    draw.text((x, y), "SERIA", font=label, fill=GREY)
    draw.text((x + 80, y - 6), seller.series, font=value, fill=INK)
    draw.text((x + 170, y), "NR", font=label, fill=GREY)
    draw.text((x + 215, y - 6), seller.number, font=value, fill=INK)
    draw.text((x + 400, y), "CNP", font=label, fill=GREY)
    draw.text((x + 460, y - 6), seller.cnp, font=value, fill=INK)
    y += 60
    field("Nume/Nom/Last name", seller.surname.upper())
    field("Prenume/Prénom/First name", " ".join(seller.given).upper())
    field("Domiciliu/Adresse/Address", seller.address)
    field(
        "Valabilitate/Validité/Validity",
        f"{ro_date(seller.issued_on)}-{ro_date(seller.valid_until)}",
    )
    draw.text(
        (54, 740), "Date fictive, pentru teste. Fictitious data, for tests.", font=label, fill=GREY
    )
    card = specimen(card, size=210, angle=18)
    if case.blurry_id:
        card = card.rotate(
            rng.uniform(3, 5),
            resample=Image.Resampling.BICUBIC,
            expand=True,
            fillcolor=(120, 110, 100),
        )
        card = card.filter(ImageFilter.GaussianBlur(1.8)).resize((1000, 670))
    return card


def sale_contract(case: Case, rng: random.Random) -> Image.Image:
    sale, contract = case.sale, case.contract
    seller, buyer = sale.seller, sale.buyer
    page = Page()
    page.centred("CONTRACT DE VÂNZARE-CUMPĂRARE", 40)
    page.centred("a unui vehicul folosit · SPECIMEN, date fictive", 26, bold=False)
    page.centred(
        f"Nr. {rng.randint(10, 999)} din {ro_date(contract.signed_on)}", 26, bold=False, gap=30
    )
    page.heading("1. Părțile")
    page.paragraph(
        f"Vânzător: {contract.seller_name}, CNP {seller.cnp}, cu actul de identitate CI seria "
        f"{seller.series} nr. {seller.number}, domiciliat în {seller.address}."
    )
    page.paragraph(
        f"Cumpărător: {buyer.full_name}, CNP {buyer.cnp}, cu actul de identitate CI seria "
        f"{buyer.series} nr. {buyer.number}, domiciliat în {buyer.address}."
    )
    page.heading("2. Obiectul contractului")
    page.paragraph(
        f"Vânzătorul vinde cumpărătorului autoturismul marca {sale.make}, modelul {sale.model}, "
        f"anul fabricației {sale.year}, cu numărul de identificare (VIN) {sale.vin} și numărul "
        f"de înmatriculare {sale.plate}."
    )
    page.heading("3. Prețul")
    page.paragraph(
        f"Prețul convenit este de {ro_money(contract.price)} lei, plătit integral de cumpărător "
        "la data semnării prezentului contract."
    )
    page.heading("4. Alte clauze")
    page.paragraph(
        "Vânzătorul declară că vehiculul îi aparține, nu este gajat și nu face obiectul vreunui "
        "litigiu. Cumpărătorul declară că a verificat starea vehiculului și o acceptă."
    )
    page.paragraph(
        f"Încheiat astăzi, {ro_date(contract.signed_on)}, la {seller.county.town}, în două "
        "exemplare, câte unul pentru fiecare parte."
    )
    page.y += 40
    left, right = MARGIN + 20, A4[0] // 2 + 40
    page.draw.text((left, page.y), "VÂNZĂTOR", font=page.strong, fill=INK)
    page.draw.text((right, page.y), "CUMPĂRĂTOR", font=page.strong, fill=INK)
    page.draw.text((left, page.y + 40), contract.seller_name, font=page.body, fill=INK)
    page.draw.text((right, page.y + 40), buyer.full_name, font=page.body, fill=INK)
    signature(page.draw, rng, left + 10, page.y + 130)
    signature(page.draw, rng, right + 10, page.y + 130)
    page.footer("Document de test, cu date fictive (SPECIMEN). Nu are valoare juridică.")
    return specimen(page.image, size=260, angle=35)


def tax_certificate(case: Case, rng: random.Random) -> Image.Image:
    certificate = case.certificate
    holder = certificate.holder
    town = case.sale.seller.county.town
    page = Page()
    page.centred(f"DIRECȚIA DE TAXE ȘI IMPOZITE LOCALE {town.upper()}", 28)
    page.centred("instituție fictivă · SPECIMEN", 22, bold=False, gap=40)
    page.centred("CERTIFICAT DE ATESTARE FISCALĂ", 40)
    page.centred("pentru persoane fizice", 26, bold=False)
    page.centred(
        f"Nr. {certificate.number} / {ro_date(certificate.issued_on)}", 26, bold=False, gap=30
    )
    page.paragraph(
        f"Ca urmare a cererii depuse, se certifică faptul că {holder.full_name}, CNP {holder.cnp}, "
        f"cu domiciliul în {holder.address}, figurează în evidența fiscală a acestei direcții cu "
        "următoarele obligații de plată, la data eliberării:"
    )
    page.y += 10
    zero = Decimal("0.00")
    for label, amount in (
        ("Impozit pe clădiri", zero),
        ("Impozit pe teren", zero),
        ("Impozit pe mijloacele de transport", certificate.transport_tax),
        ("Amenzi", certificate.fines),
    ):
        page.row(label, f"{ro_money(amount)} lei")
    page.draw.line((MARGIN + 20, page.y, A4[0] - MARGIN - 20, page.y), fill=INK, width=2)
    page.y += 12
    page.row("Total obligații de plată", f"{ro_money(certificate.debt)} lei", bold=True)
    page.y += 30
    page.paragraph(
        f"Prezentul certificat s-a eliberat la data de {ro_date(certificate.issued_on)}, pentru "
        "a servi la scoaterea din evidența fiscală a unui mijloc de transport."
    )
    page.y += 40
    page.draw.text((MARGIN + 20, page.y), "Întocmit,", font=page.body, fill=INK)
    signature(page.draw, rng, MARGIN + 30, page.y + 80)
    # A round stamp that says what it is.
    cx, cy, r = A4[0] - MARGIN - 160, page.y + 80, 110
    page.draw.ellipse((cx - r, cy - r, cx + r, cy + r), outline=PEN, width=5)
    stamp = font(30, bold=True)
    width = page.draw.textlength("SPECIMEN", font=stamp)
    page.draw.text((cx - width / 2, cy - 20), "SPECIMEN", font=stamp, fill=PEN)
    page.footer("Document de test, cu date fictive (SPECIMEN). Nu are valoare juridică.")
    return specimen(page.image, size=260, angle=35)


def save_pdf(image: Image.Image, path: Path, made_on: date) -> None:
    """An image-only PDF, as a scanner makes. Fixed dates keep the file the same each time."""
    when = datetime.combine(made_on, time(), tzinfo=UTC).utctimetuple()
    image.save(
        path,
        "PDF",
        resolution=DPI,
        title="SPECIMEN",
        producer="synthetic_documents",
        creationDate=when,
        modDate=when,
    )
