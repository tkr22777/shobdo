from discovery.prompt import build_user_prompt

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
