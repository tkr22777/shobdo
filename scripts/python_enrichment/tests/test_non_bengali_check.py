import pytest

from cleanup.non_bengali_check import classify, scan_doc, scan_text, summarize


@pytest.mark.parametrize("ch", list("শব্দকখগ") + ["ং", "ঁ", "়", "্", " ", "-"])
def test_bengali_letters_signs_space_and_hyphen_are_allowed_everywhere(ch):
    assert classify(ch, "spelling") is None and classify(ch, "text") is None


@pytest.mark.parametrize("ch", list(",;:.?!'\"()") + ["।", "…", "—", "“", "”"])
def test_ordinary_punctuation_is_fine_in_text_but_not_in_a_spelling(ch):
    assert classify(ch, "text") is None
    assert classify(ch, "spelling") == "punctuation"


def test_digits_latin_and_other_scripts_are_reported():
    assert classify("a", "text") == "latin" and classify("Z", "spelling") == "latin"
    assert classify("7", "text") == "ascii_digit"
    assert classify("१", "text") == "foreign_script:DEVANAGARI"  # a Devanagari digit
    assert classify("ж", "text") == "foreign_script:CYRILLIC"
    assert classify("피", "text") == "foreign_script:HANGUL"
    assert classify("क", "text") == "foreign_script:DEVANAGARI"


def test_bengali_digits_are_fine_in_text_but_suspicious_in_a_spelling():
    assert classify("৯", "text") is None
    assert classify("৯", "spelling") == "bengali_digit"


def test_zero_width_joiners_are_listed_for_review_not_flagged_as_problems():
    assert classify("\u200d", "spelling") == "zero_width"
    s = summarize(scan_doc({"id": "1", "spelling": "র\u200dযাব", "meanings": {}}))
    assert s["distinct_words_with_a_problem"] == 0


def test_odd_spaces_and_control_characters_are_symbols():
    assert classify("\u00a0", "text") == "symbol_or_control"
    assert classify("\u0007", "text") == "symbol_or_control"
    assert classify("\u200b", "text") == "symbol_or_control"


def test_scan_text_groups_characters_by_category():
    found = scan_text("কখa1ж", "text")
    assert set(found) == {"latin", "ascii_digit", "foreign_script:CYRILLIC"}


def test_scan_doc_checks_every_field_and_names_it():
    doc = {
        "id": "WD-1",
        "spelling": "আম7",
        "meanings": {
            "M1": {
                "text": "ফল ж",
                "exampleSentence": "আমটা ভালো। ok",
                "pronunciation": None,
                "synonyms": ["ফল", "फल"],
                "antonyms": ["x"],
            }
        },
    }
    got = {(f["field"], f["category"]) for f in scan_doc(doc)}
    assert got == {
        ("spelling", "ascii_digit"),
        ("meaning", "foreign_script:CYRILLIC"),
        ("example", "latin"),
        ("synonym", "foreign_script:DEVANAGARI"),
        ("antonym", "latin"),
    }
    assert all(f["word_id"] == "WD-1" for f in scan_doc(doc))


def test_a_clean_word_has_no_findings():
    doc = {
        "id": "1",
        "spelling": "আড়-কাঠি",
        "meanings": {
            "M": {
                "text": "অর্থ (সংক্ষেপে); ঠিক?",
                "exampleSentence": "বাক্য। “উদ্ধৃতি”",
                "synonyms": ["ক"],
                "antonyms": [],
            }
        },
    }
    assert scan_doc(doc) == []


def test_summary_counts_findings_and_distinct_words():
    f = scan_doc(
        {
            "id": "1",
            "spelling": "ক",
            "meanings": {"M": {"text": "a b", "synonyms": [], "antonyms": []}},
        }
    )
    f += scan_doc({"id": "2", "spelling": "খ7", "meanings": {}})
    s = summarize(f)
    assert s["by_category_and_field"] == {
        "ascii_digit / spelling": 1,
        "latin / meaning": 1,
    }
    assert s["distinct_words_with_a_problem"] == 2


def test_spellings_are_checked_more_strictly_than_running_text():
    doc = {
        "id": "WD-1",
        "spelling": "আম।৯",  # a full stop and a Bengali digit do not belong in a spelling
        "meanings": {
            "M": {
                "text": "আম।৯",
                "exampleSentence": "আম।৯",
                "synonyms": [],
                "antonyms": [],
            }
        },
    }
    got = {(f["field"], f["category"]) for f in scan_doc(doc)}
    assert got == {
        ("spelling", "punctuation"),
        ("spelling", "bengali_digit"),
    }  # same text is fine as a meaning/example
