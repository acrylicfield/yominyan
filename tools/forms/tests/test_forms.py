"""Runs both generators on small excerpts of their sources and reads the finished dictionaries."""

import json
import re
import sys
import unicodedata
import zipfile
from pathlib import Path

import jsonschema
import pytest

import make_ru_forms
import make_sk_forms

TESTS = Path(__file__).parent
SCHEMAS = TESTS.parents[2] / "third_party/yomitan/ext/data/schemas"


@pytest.fixture
def generate(tmp_path, monkeypatch):
    """Returns a function that runs a generator as a command and returns its output's path."""

    def run(module, source: str, *options: object) -> Path:
        output = tmp_path / "forms.zip"
        arguments = [module.__name__, "--source", TESTS / source, "-o", output, *options]
        monkeypatch.setattr(sys, "argv", [str(argument) for argument in arguments])
        module.main()
        return output

    return run


@pytest.fixture
def dictionary(tmp_path):
    """Returns a function that writes a Yomitan dictionary with some headwords and one form-of entry."""

    def write(*headwords: str, form: str = "слон") -> Path:
        path = tmp_path / f"{headwords[0]}.zip"
        rows = [
            [headword, "", "", "", 0, ["definition"], 0, ""]
            for headword in headwords
        ]  # fmt: skip
        rows.append([form, "", "", "", 0, [["лемма", ["pl"]]], 0, ""])
        with zipfile.ZipFile(path, "w") as archive:
            archive.writestr("index.json", '{"title": "test", "format": 3, "revision": "1"}')
            archive.writestr("term_bank_1.json", json.dumps(rows))
        return path

    return write


def read_forms(path: Path) -> dict[str, list]:
    """Returns the definitions of every form."""
    forms = {}
    with zipfile.ZipFile(path) as archive:
        for name in archive.namelist():
            if name.startswith("term_bank"):
                forms |= {row[0]: row[5] for row in json.loads(archive.read(name))}
    return forms


@pytest.mark.parametrize(
    ("module", "source", "language"),
    [(make_ru_forms, "ru.xml", "ru"), (make_sk_forms, "sk.txt", "sk")],
)
def test_output_is_a_valid_yomitan_dictionary(generate, module, source, language):
    path = generate(module, source)

    with zipfile.ZipFile(path) as archive:
        contents = {name: json.loads(archive.read(name)) for name in archive.namelist()}
    index = contents.pop("index.json")
    jsonschema.validate(index, json.loads((SCHEMAS / "dictionary-index-schema.json").read_text()))
    assert (index["title"], index["sourceLanguage"]) == (f"Yominyan {language} forms", language)
    assert re.fullmatch(r"\d{4}\.\d\d\.\d\d", index["revision"])
    assert contents
    for bank in contents.values():
        jsonschema.validate(bank, json.loads((SCHEMAS / "dictionary-term-bank-v3-schema.json").read_text()))


def test_russian_noun_forms_lead_to_the_lemma(generate):
    forms = read_forms(generate(make_ru_forms, "ru.xml"))

    assert forms["книгами"] == [["книга", ["ins", "pl"]]]
    assert "книга" not in forms


def test_analyses_that_differ_only_in_case_are_joined(generate):
    forms = read_forms(generate(make_ru_forms, "ru.xml"))

    assert forms["книги"] == [["книга", ["gen", "sg"]], ["книга", ["nom/acc", "pl"]]]
    assert forms["книге"] == [["книга", ["dat/loc", "sg"]]]
    assert forms["высокой"] == [["высокий", ["gen/ins", "sg", "fem"]]]


def test_russian_verb_forms_lead_to_the_infinitive(generate):
    forms = read_forms(generate(make_ru_forms, "ru.xml"))

    assert forms["читал"] == [["читать", ["past", "sg", "masc"]]]
    assert forms["читаю"] == [["читать", ["pres", "1st", "sg"]]]
    assert forms["читай"] == [["читать", ["imp", "sg"]]]


def test_participles_lead_to_the_verb_and_to_their_own_entry(generate):
    forms = read_forms(generate(make_ru_forms, "ru.xml"))
    grammar = ["participle", "act", "pres", "gen", "sg", "masc"]

    assert forms["читающего"] == [["читающий", grammar], ["читать", grammar]]
    assert [lemma for lemma, _ in forms["читающий"]] == ["читать"]


def test_comparatives_and_superlatives_lead_to_the_adjective(generate):
    forms = read_forms(generate(make_ru_forms, "ru.xml"))

    assert forms["выше"] == [["высокий", ["comp"]]]
    assert [lemma for lemma, _ in forms["высочайшему"]] == ["высочайший", "высокий"]


def test_unlinked_and_differently_linked_lexemes_stay_apart(generate):
    forms = read_forms(generate(make_ru_forms, "ru.xml"))

    # the test source links "книга" and "читать" as an aspect pair, which is no form
    assert all(lemma == "читать" for lemma, _ in forms["читал"])


def test_only_forms_yomitan_cannot_find_get_a_spelling_without_yo(generate):
    forms = read_forms(generate(make_ru_forms, "ru.xml"))

    assert forms["елке"] == forms["ёлке"] == [["ёлка", ["dat", "sg"]]]
    # Yomitan itself also tries "ёлку" for "елку"
    assert "ёлку" in forms
    assert "елку" not in forms


def test_names_are_capitalized(generate):
    forms = read_forms(generate(make_ru_forms, "ru.xml"))

    assert forms["анной"] == [["Анна", ["ins", "sg"]]]
    assert "анна" not in forms


def test_lemma_filter_keeps_only_headwords_and_their_spelling(generate, dictionary):
    options = ["--only-lemmas-in", dictionary("Книга", form="читать"), dictionary("елка")]

    forms = read_forms(generate(make_ru_forms, "ru.xml", *options))

    lemmas = set()
    for definitions in forms.values():
        lemmas |= {lemma for lemma, _ in definitions}
    # "читать" is only a form-of entry in the dictionary, so its forms would lead nowhere
    assert lemmas == {"Книга", "елка"}


def test_decomposed_twins_of_headwords_add_nothing(generate, dictionary):
    headwords = ["čítať", unicodedata.normalize("NFD", "čítať")]

    forms = read_forms(generate(make_sk_forms, "sk.txt", "--only-lemmas-in", dictionary(*headwords)))

    assert forms["čítam"] == [["čítať", ["pres", "1st", "sg"]]]


def test_slovak_forms_lead_to_the_lemma(generate):
    forms = read_forms(generate(make_sk_forms, "sk.txt"))

    assert forms["knihami"] == [["kniha", ["ins", "pl"]]]
    assert forms["knihy"] == [["kniha", ["gen", "sg"]], ["kniha", ["nom", "pl"]]]
    assert forms["čítam"] == [["čítať", ["pres", "1st", "sg"]]]
    assert forms["lepšie"] == [["dobre", ["comp"]]]
    assert forms["Pražáka"] == [["Pražák", ["gen", "sg"]]]


def test_slovak_genders_are_joined_or_left_out_when_all_apply(generate):
    forms = read_forms(generate(make_sk_forms, "sk.txt"))

    assert forms["čítal"] == [["čítať", ["past", "sg", "masc"]]]
    assert forms["pekných"] == [["pekný", ["gen", "pl"]]]
    assert forms["peknejšieho"] == [["pekný", ["gen", "comp", "sg", "masc anim"]]]


def test_negated_slovak_verbs_lead_to_the_affirmative_verb(generate, dictionary):
    forms = read_forms(generate(make_sk_forms, "sk.txt", "--only-lemmas-in", dictionary("čítať")))

    assert forms["nečítam"] == [["čítať", ["neg", "pres", "1st", "sg"]]]
    assert forms["nečítať"] == [["čítať", ["neg"]]]


def test_download_tries_the_next_address_and_reuses_the_file(tmp_path):
    source = tmp_path / "source"
    source.write_text("content")
    urls = [(tmp_path / "missing").as_uri(), source.as_uri()]
    target = tmp_path / "downloads" / "file"

    make_ru_forms.forms_dictionary.download(urls, target)
    source.write_text("changed")
    make_ru_forms.forms_dictionary.download(urls, target)

    assert target.read_text() == "content"
    with pytest.raises(SystemExit):
        make_ru_forms.forms_dictionary.download(urls[:1], tmp_path / "other")
