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
