from cleanup.non_bengali_fix import (
    devanagari_to_bengali,
    doc_updates,
    fix_text,
    plan_doc,
    tier_of,
)


def test_devanagari_letters_become_the_bengali_letter_of_the_same_name():
    assert fix_text("নौ", "synonym") == ("নৌ", ["devanagari"])
    assert fix_text("আज्ञাবহ", "antonym")[0] == "আজ্ঞাবহ"


def test_a_repeated_vowel_sign_left_by_the_glitch_is_collapsed():
    assert fix_text("ठिकाানা", "synonym")[0] == "ঠিকানা"


def test_a_letter_without_a_bengali_twin_leaves_the_text_untouched():
    assert (
        devanagari_to_bengali("\u0933ম") is None
    )  # Devanagari LLA has no Bengali counterpart
    assert fix_text("\u0933ম", "synonym") == ("\u0933ম", [])


def test_other_scripts_are_never_guessed():
    assert fix_text("খুবই نحুশ", "meaning") == ("খুবই نحুশ", [])
    assert fix_text("মনে মনে 冷静", "example") == ("মনে মনে 冷静", [])


def test_a_mixed_string_with_another_script_is_not_half_repaired():
    assert fix_text("दिশা ж", "meaning") == ("दिশা ж", [])


def test_ascii_digits_become_bengali_digits_but_not_inside_latin_tokens():
    assert (
        fix_text("২০ জন, 16 টি, 3.5 ঘণ্টা", "meaning")[0] == "২০ জন, ১৬ টি, ৩.৫ ঘণ্টা"
    )
    assert fix_text("H2O ও CO2 গ্যাস", "meaning") == ("H2O ও CO2 গ্যাস", [])


def test_eng_markup_is_stripped_and_the_gloss_kept():
    assert fix_text("বাদ্যযন্ত্র, <eng>cymbal</eng>; মন্দিরা", "meaning") == (
        "বাদ্যযন্ত্র, cymbal; মন্দিরা",
        ["markup"],
    )


def test_spellings_are_never_changed():
    assert fix_text("24টি", "spelling") == ("24টি", [])
    assert fix_text("दिশা", "spelling") == ("दिশা", [])


def test_repairs_are_idempotent():
    for text in ("নौ", "ठिकाানা", "১২ and 12", "<eng>x</eng> y"):
        once = fix_text(text, "meaning")[0]
        assert fix_text(once, "meaning") == (once, [])


def test_synonym_tiers():
    known = {"নৌ"}
    assert (
        tier_of("synonym", "নौ", "নৌ", known) == "A"
    )  # repaired text is an existing word
    assert (
        tier_of("synonym", "তुरंग", "তুরংগ", known) == "B"
    )  # pure Bengali, unknown word
    assert tier_of("synonym", "x ж", "x ж", known) == "C"
    assert tier_of("meaning", "a", "b", known) == "text"


def test_plan_doc_names_the_exact_place_and_changes_nothing_in_the_doc():
    doc = {"_id": "oid1", "id": "WD-1", "spelling": "জাহাজ", "meanings": {"M1": {
        "text": "জলযান <eng>ship</eng>", "exampleSentence": "ভালো।", "synonyms": ["নौ", "তরী"], "antonyms": []}}}  # fmt: skip
    before = repr(doc)
    plans = plan_doc(doc, {"নৌ"})
    assert {(p["field"], p["index"], p["after"], p["tier"]) for p in plans} == {
        ("meaning", None, "জলযান ship", "text"),
        ("synonym", 0, "নৌ", "A"),
    }
    assert repr(doc) == before and all(
        p["doc_id"] == "oid1" and p["meaning_id"] == "M1" for p in plans
    )


def _doc(meanings):
    return {"_id": "o", "id": "WD-1", "spelling": "শব্দ", "meanings": meanings}


def test_doc_updates_sets_only_the_paths_that_change():
    doc = _doc(
        {
            "M1": {
                "text": "২ জন <eng>two</eng>",
                "exampleSentence": "ঠিক।",
                "synonyms": ["নौ", "তরী"],
                "antonyms": [],
            }
        }
    )
    updates, skipped = doc_updates(doc)
    assert updates == {
        "meanings.M1.text": "২ জন two",
        "meanings.M1.synonyms": ["নৌ", "তরী"],
    }
    assert skipped == 0


def test_a_repair_that_would_duplicate_another_meaning_is_skipped_not_applied():
    doc = _doc({"M1": {"text": "সংখ্যা 5"}, "M2": {"text": "সংখ্যা ৫"}})
    updates, skipped = doc_updates(doc)
    assert "meanings.M1.text" not in updates and skipped == 1


def test_synonyms_that_become_identical_are_collapsed_keeping_order():
    doc = _doc({"M1": {"text": "অর্থ", "synonyms": ["নौ", "নৌ", "তরী"]}})
    assert doc_updates(doc)[0] == {"meanings.M1.synonyms": ["নৌ", "তরী"]}


def test_doc_updates_never_touches_the_spelling_and_is_idempotent():
    doc = _doc({"M1": {"text": "২ জন <eng>two</eng>", "synonyms": ["নौ"]}})
    doc["spelling"] = "24টি"
    updates, _ = doc_updates(doc)
    assert not any(k == "spelling" for k in updates)
    for path, value in updates.items():
        _, mid, key = path.split(".")
        doc["meanings"][mid][key] = value
    assert doc_updates(doc) == ({}, 0)
