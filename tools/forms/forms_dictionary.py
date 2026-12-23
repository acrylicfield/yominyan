"""Shared parts of the forms-dictionary generators: grammar labels, lemma filters and the Yomitan zip."""

import argparse
import json
import re
import shutil
import sys
import unicodedata
import urllib.error
import urllib.request
import zipfile
from collections import defaultdict
from collections.abc import Iterable, Iterator
from datetime import date
from pathlib import Path

TERMS_PER_BANK = 10_000

# the order in which an analysis is shown, such as "past, sg, masc" or "ins, pl"
CATEGORIES = ("polarity", "verb form", "voice", "tense", "person", "case", "degree", "number", "gender")

LABEL_ORDER = (
    "nom", "gen", "part", "dat", "acc", "ins", "loc", "voc",
    "sg", "pl", "masc", "masc anim", "masc inan", "fem", "neut",
)  # fmt: skip

# a form that is the same for all of these needs no gender
EVERY_GENDER = {"masc anim", "masc inan", "fem", "neut"}

STRESS_MARKS = re.compile("[\u0300\u0301]")

# category → label, for example {"case": "ins", "number": "pl"}
type Analysis = dict[str, str]


class FormCollector:
    """Collects which lemmas a form belongs to, and with which grammar."""

    def __init__(self) -> None:
        self._analyses: dict[str, dict[str, list[Analysis]]] = defaultdict(lambda: defaultdict(list))

    def add(self, form: str, lemma: str, analysis: Analysis) -> None:
        """Adds one analysis of a form. A form that equals its lemma needs no entry."""
        if form == lemma:
            return
        analyses = self._analyses[form][lemma]
        if analysis not in analyses:
            analyses.append(analysis)

    def __len__(self) -> int:
        return len(self._analyses)

    def term_rows(self) -> Iterator[list]:
        """Yields one term-bank row per form, with a ``[lemma, labels]`` definition for each analysis."""
        for form in sorted(self._analyses):
            definitions = []
            for lemma, analyses in self._analyses[form].items():
                for analysis in merge_analyses(analyses):
                    definitions.append([lemma, labels_of(analysis)])
            yield [form, "", "", "", 0, definitions, 0, ""]


def merge_analyses(analyses: list[Analysis]) -> list[Analysis]:
    """Joins analyses that differ in one category, so "gen sg" and "dat sg" become "gen/dat sg"."""
    if len(analyses) == 1:
        return analyses
    for category in ("case", "gender", "number"):
        analyses = _merge_category(analyses, category)
    return analyses


def _merge_category(analyses: list[Analysis], category: str) -> list[Analysis]:
    groups: dict[tuple, list[str]] = defaultdict(list)
    for analysis in analyses:
        others = dict(analysis)
        label = others.pop(category, "")
        # tells analyses with and without the category apart
        groups[(category in analysis, tuple(sorted(others.items())))].append(label)

    merged = []
    for (has_category, others), labels in groups.items():
        analysis = dict(others)
        if has_category and not set(labels) >= EVERY_GENDER:
            analysis[category] = _join_labels(labels)
        merged.append(analysis)
    return merged


def _join_labels(labels: list[str]) -> str:
    unique = set(labels)
    if "nom" in unique:
        # Slovak's vocative almost always equals the nominative
        unique.discard("voc")
    if unique >= {"masc anim", "masc inan"}:
        unique = unique - {"masc anim", "masc inan"} | {"masc"}
    return "/".join(sorted(unique, key=_label_rank))


def _label_rank(label: str) -> tuple[int, str]:
    first = label.split("/")[0]
    return (LABEL_ORDER.index(first) if first in LABEL_ORDER else len(LABEL_ORDER), label)


def labels_of(analysis: Analysis) -> list[str]:
    """Returns the labels in the order readers expect; forms without grammar get ``form``."""
    labels = [
        analysis[category]
        for category in CATEGORIES
        if category in analysis
    ]  # fmt: skip
    return labels or ["form"]


def normalize_lemma(text: str) -> str:
    """Folds what dictionaries write differently: case, stress marks and ё."""
    without_stress = STRESS_MARKS.sub("", unicodedata.normalize("NFD", text))
    return unicodedata.normalize("NFC", without_stress).lower().replace("ё", "е")


class LemmaFilter:
    """Knows how the given dictionaries write their headwords, and leaves out lemmas they lack."""

    def __init__(self, dictionaries: Iterable[Path]) -> None:
        self._spellings: dict[str, set[str]] = defaultdict(set)
        for path in dictionaries:
            for headword in read_headwords(path):
                # some dictionaries repeat headwords with decomposed letters
                self._spellings[normalize_lemma(headword)].add(unicodedata.normalize("NFC", headword))

    def spellings(self, lemma: str) -> list[str]:
        """Returns the dictionaries' spellings of a lemma; none when no dictionary has it."""
        return sorted(self._spellings.get(normalize_lemma(lemma), ()))


class EveryLemma:
    """Stands in for :class:`LemmaFilter` when the output should have all lemmas of the source."""

    def spellings(self, lemma: str) -> list[str]:
        return [lemma]


def read_headwords(path: Path) -> Iterator[str]:
    """Yields the headwords a Yomitan dictionary defines. Its own form-of entries do not count."""
    with zipfile.ZipFile(path) as archive:
        for name in archive.namelist():
            if not re.fullmatch(r"term_bank_\d+\.json", name):
                continue
            for row in json.loads(archive.read(name)):
                if any(not isinstance(definition, list) for definition in row[5]):
                    yield row[0]


def write_dictionary(path: Path, index: dict, rows: Iterable[list]) -> int:
    """Writes a Yomitan dictionary and returns its number of terms."""
    count = 0
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as archive:
        archive.writestr("index.json", _to_json({"format": 3, "sequenced": False, **index}))
        for number, bank in enumerate(_split(rows, TERMS_PER_BANK), start=1):
            archive.writestr(f"term_bank_{number}.json", _to_json(bank))
            count += len(bank)
    return count


def _to_json(value: object) -> str:
    return json.dumps(value, ensure_ascii=False, separators=(",", ":"))


def _split(rows: Iterable[list], size: int) -> Iterator[list[list]]:
    bank = []
    for row in rows:
        bank.append(row)
        if len(bank) == size:
            yield bank
            bank = []
    if bank:
        yield bank


def today_revision() -> str:
    """Returns today as a revision that Yomitan and Yominyan compare number by number."""
    return date.today().strftime("%Y.%m.%d")


def download(urls: list[str], target: Path) -> Path:
    """Downloads the first address that works, unless an earlier run already did."""
    if target.exists():
        print(f"Using {target}", file=sys.stderr)
        return target

    target.parent.mkdir(parents=True, exist_ok=True)
    unfinished = target.with_suffix(target.suffix + ".part")
    for url in urls:
        print(f"Downloading {url}", file=sys.stderr)
        try:
            with urllib.request.urlopen(url, timeout=120) as response, unfinished.open("wb") as output:
                shutil.copyfileobj(response, output)
        except (urllib.error.URLError, TimeoutError) as error:
            print(f"  {error}", file=sys.stderr)
            continue
        return unfinished.rename(target)
    raise SystemExit("No address works; download the file yourself and pass it with --source")


def parse_arguments(description: str, default_output: str) -> argparse.Namespace:
    """Reads the options both generators share."""
    parser = argparse.ArgumentParser(description=description)
    parser.add_argument(
        "--only-lemmas-in",
        nargs="+",
        type=Path,
        default=[],
        metavar="ZIP",
        help="keep only forms of headwords in these Yomitan dictionaries (recommended: the output is much smaller)",
    )
    parser.add_argument("--source", type=Path, metavar="FILE", help="read this file; downloads nothing")
    parser.add_argument("-o", "--output", type=Path, default=Path(default_output), metavar="ZIP")
    return parser.parse_args()


def lemma_filter(dictionaries: list[Path]) -> LemmaFilter | EveryLemma:
    return LemmaFilter(dictionaries) if dictionaries else EveryLemma()
