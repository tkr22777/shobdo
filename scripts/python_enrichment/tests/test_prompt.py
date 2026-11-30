from discovery.prompt import SYSTEM_PROMPT, build_user_prompt

WORDS = ["কলা", "কলি"]


def test_first_range_is_open_below():
    p = build_user_prompt(WORDS, "", "খ")
    assert "beginning of the dictionary" in p and '"খ" (exclusive)' in p


def test_last_range_is_open_above():
    p = build_user_prompt(WORDS, "ম", None)
    assert '"ম" (inclusive)' in p and "end of the dictionary" in p


def test_middle_range_has_both_bounds_and_lists_the_words():
    p = build_user_prompt(WORDS, "ক", "খ")
    assert '"ক" (inclusive)' in p and '"খ" (exclusive)' in p
    assert '"কলা", "কলি"' in p and "(2)" in p


def test_system_prompt_names_every_key_of_a_cleaned_entry():
    for key in (
        "word",
        "meaning",
        "part_of_speech",
        "example_sentence",
        "synonyms",
        "antonyms",
    ):
        assert f'"{key}"' in SYSTEM_PROMPT


def test_system_prompt_asks_for_phrases_and_an_array():
    assert "idioms" in SYSTEM_PROMPT and "phrases" in SYSTEM_PROMPT.lower()
    assert "JSON array" in SYSTEM_PROMPT


def test_prompt_examples_are_valid_json_with_the_exact_headword_in_each_sentence():
    import json
    import unicodedata

    block = SYSTEM_PROMPT[SYSTEM_PROMPT.index("[\n  {") : SYSTEM_PROMPT.rindex("]") + 1]
    examples = json.loads(block)
    assert len({e["word"] for e in examples}) >= 3
    assert (
        max(
            sum(e["word"] == w for e in examples) for w in {e["word"] for e in examples}
        )
        >= 10
    )
    nfc = lambda s: unicodedata.normalize("NFC", s)  # noqa: E731
    assert all(nfc(e["word"]) in nfc(e["example_sentence"]) for e in examples)
