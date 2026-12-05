import json
import re
import unicodedata
from pathlib import Path

import pytest
from generation.batch_entries import (
    build_user_message,
    check_answer,
    combine,
    contains_word,
    plan,
    split_batches,
)

from generation import batch_entries as be

PROMPT = (
    Path(be.__file__).with_name("entry_batch_prompt.md").read_text(encoding="utf-8")
)


def entry(word="নদী", **changes):
    base = {
        "word": word,
        "meaning": "জলের স্বাভাবিক বড় ধারা",
        "part_of_speech": "বিশেষ্য",
        "example_sentence": f"গ্রামের পাশ দিয়ে একটি {word} বয়ে গেছে।",
        "synonyms": ["তটিনী"],
        "antonyms": [],
    }
    return {**base, **changes}


def check(items, words=("নদী",)):
    return check_answer(json.dumps(items, ensure_ascii=False), list(words))


def reason(items, word="নদী"):
    return check(items, [word])["failed"].get(word)


# ── batches and the user message ─────────────────────────────────────────────


def test_words_are_split_into_batches_of_the_given_size():
    assert split_batches(list("কখগঘঙ"), 2) == [["ক", "খ"], ["গ", "ঘ"], ["ঙ"]]
    assert split_batches([], 2) == []


def test_the_message_numbers_each_word_and_says_where_the_dictionary_uses_it():
    items = [
        {"word": "আশাব্যঞ্জক", "context": {"entry": "অন্ধকারময়", "field": "antonym", "text": "আশাব্যঞ্জক"}},
        {"token": "আবেগিক", "context": {"entry": "দোলায়িত", "field": "meaning", "text": "মানসিক বা আবেগিক অস্থিরতা"}},
        {"word": "চোখেমুখে", "context": "তার চোখেমুখে ভয়"},
        "নদী",
    ]  # fmt: skip
    assert build_user_message(items).splitlines() == [
        "Words (4):",
        '1. আশাব্যঞ্জক | antonym of "অন্ধকারময়"',
        '2. আবেগিক | in the meaning of "দোলায়িত": "মানসিক বা আবেগিক অস্থিরতা"',
        "3. চোখেমুখে | তার চোখেমুখে ভয়",
        "4. নদী",
    ]


# ── checks on an answer ──────────────────────────────────────────────────────


def test_a_good_entry_passes_with_exactly_the_six_keys():
    result = check([entry()])
    assert result["failed"] == {} and result["declined"] == {}
    assert list(result["entries"]) == ["নদী"]
    assert tuple(result["entries"]["নদী"][0]) == be.KEYS


@pytest.mark.parametrize("raw", ["", "not json", '{"word": "নদী"}', None, "7"])
def test_an_answer_that_is_not_a_json_list_fails_every_word(raw):
    result = check_answer(raw, ["নদী", "বন"])
    assert result["entries"] == {} and set(result["failed"]) == {"নদী", "বন"}


def test_a_word_the_model_skipped_is_marked_not_answered():
    result = check([entry()], ["নদী", "বন"])
    assert list(result["entries"]) == ["নদী"]
    assert result["failed"] == {"বন": "not answered"}


def test_an_extra_or_a_missing_key_fails_the_word():
    assert "note" in reason([entry(note="x")])
    short = entry()
    del short["antonyms"]
    assert "antonyms" in reason([short])


def test_wrong_value_types_fail_the_word():
    assert reason([entry(synonyms="তটিনী")]) == "synonyms is not a list of text"
    assert reason([entry(antonyms=[1])]) == "antonyms is not a list of text"
    assert reason([entry(meaning=None)]) == "meaning is not text"


def test_the_example_sentence_must_contain_the_word():
    bad = entry(example_sentence="গ্রামের পাশ দিয়ে জল বয়ে গেছে।")
    assert reason([bad]) == "example sentence does not contain the word exactly"


def test_a_word_with_an_added_ending_or_inside_another_word_does_not_count():
    assert contains_word("নদী শুকিয়ে গেছে।", "নদী")
    assert contains_word("ওই যে নদী।", "নদী")
    assert contains_word("এ কোন্ ‘নদী’, কে জানে!", "নদী")
    assert not contains_word("নদীর জল শুকিয়ে গেছে।", "নদী")  # ending added
    assert not contains_word("উপনদী শুকিয়ে গেছে।", "নদী")  # part of a longer word
    assert not contains_word("নদ শুকিয়ে গেছে।", "নদী")  # ending dropped
    assert reason([entry(example_sentence="নদীর জল শুকিয়ে গেছে।")])


def test_the_word_is_found_whatever_unicode_form_the_answer_uses():
    word = unicodedata.normalize("NFC", "আয়ুরেখো")
    decomposed = unicodedata.normalize("NFD", word)  # ো as ে + া
    composed = word.replace("য়", "য়")  # precomposed য়
    assert len({word, decomposed, composed}) == 3
    assert contains_word(f"তার {decomposed} ফুরিয়ে এল।", composed)
    for form in (decomposed, composed):
        item = entry(
            form, example_sentence=f"তার {form} ফুরিয়ে এল।", meaning="জীবনকাল"
        )
        result = check([item], [word])
        assert result["failed"] == {} and result["entries"][word][0]["word"] == word


def test_all_text_in_the_result_is_nfc():
    nfd = unicodedata.normalize("NFD", "ভালো বোধ")  # ো splits into ে + া
    assert nfd != unicodedata.normalize("NFC", nfd)
    item = entry(
        meaning=f"  {nfd} ", synonyms=[nfd], antonyms=[nfd], part_of_speech=nfd
    )
    item["example_sentence"] = f"নদী {nfd}।"
    cleaned = check([item])["entries"]["নদী"][0]
    texts = [cleaned[k] for k in ("meaning", "part_of_speech", "example_sentence")]
    texts += cleaned["synonyms"] + cleaned["antonyms"]
    assert all(t == unicodedata.normalize("NFC", t).strip() for t in texts)


def test_the_meaning_must_not_be_empty_or_contain_the_word():
    assert reason([entry(meaning="  ")]) == "empty meaning"
    assert reason([entry(meaning="বড় নদী বা জলধারা")]) == "meaning contains the word"


def test_an_empty_part_of_speech_fails_the_word():
    assert reason([entry(part_of_speech="")]) == "empty part_of_speech"


@pytest.mark.parametrize("field", ["meaning", "synonyms", "antonyms"])
@pytest.mark.parametrize("foreign", ["river", "नदी", "rivière"])
def test_latin_or_another_script_fails_meaning_synonyms_and_antonyms(field, foreign):
    value = f"জলধারা {foreign}" if field == "meaning" else ["তটিনী", foreign]
    assert reason([entry(**{field: value})]) == f"non-Bangla letters in {field}"


def test_a_part_of_speech_in_english_fails_the_word():
    assert (
        reason([entry(part_of_speech="noun")]) == "non-Bangla letters in part_of_speech"
    )


def test_digits_and_punctuation_are_not_foreign_letters():
    assert check([entry(meaning="জলধারা (১) — 2টি; বড়, ‘স্রোত’।")])["failed"] == {}


def test_repeated_meanings_synonyms_and_the_word_itself_are_removed():
    items = [
        entry(synonyms=["তটিনী", "নদী", " তটিনী ", "", "স্রোতস্বিনী"]),
        entry(),  # the same meaning again
        entry(meaning="অন্য অর্থ"),
    ]
    entries = check(items)["entries"]["নদী"]
    assert [e["meaning"] for e in entries] == ["জলের স্বাভাবিক বড় ধারা", "অন্য অর্থ"]
    assert entries[0]["synonyms"] == ["তটিনী", "স্রোতস্বিনী"]


def test_one_bad_meaning_fails_the_whole_word():
    result = check([entry(), entry(meaning="অন্য river")])
    assert result["entries"] == {} and "নদী" in result["failed"]


def test_entries_for_words_that_were_not_asked_are_ignored():
    result = check([entry(), entry("পাহাড়"), "junk", {"word": 5}])
    assert list(result["entries"]) == ["নদী"] and result["failed"] == {}


def test_a_word_returned_with_a_changed_spelling_counts_as_not_answered():
    assert reason([entry("নদ")]) == "not answered"


# ── declined words ───────────────────────────────────────────────────────────


def test_a_declined_word_is_recorded_and_gets_no_entries():
    items = [
        {"word": "নদীতে", "declined": "inflected", "root": "নদী", "reason": "locative"},
        {"word": "কখজ", "declined": "not_a_word", "root": "", "reason": "random"},
    ]
    result = check(items, ["নদীতে", "কখজ"])
    assert result["entries"] == {} and result["failed"] == {}
    assert result["declined"] == {
        "নদীতে": {"declined": "inflected", "root": "নদী", "reason": "locative"},
        "কখজ": {"declined": "not_a_word", "root": "", "reason": "random"},
    }


def test_a_bad_decline_fails_the_word():
    no_root = {"word": "নদীতে", "declined": "inflected", "root": ""}
    assert reason([no_root], "নদীতে") == "declined as inflected without a root"
    same = {"word": "নদীতে", "declined": "inflected", "root": "নদীতে"}
    assert reason([same], "নদীতে") == "declined as inflected without a root"
    odd = {"word": "নদী", "declined": "boring"}
    assert reason([odd]) == "unknown kind of decline"


def test_a_word_both_declined_and_given_entries_fails():
    items = [entry(), {"word": "নদী", "declined": "not_a_word", "root": ""}]
    assert reason(items) == "both declined and given entries"


def test_every_requested_word_lands_in_exactly_one_group():
    words = ["নদী", "নদীতে", "বন", "পাহাড়"]
    items = [
        entry(),
        {"word": "নদীতে", "declined": "inflected", "root": "নদী"},
        entry("বন", meaning="river"),
    ]
    result = check(items, words)
    groups = [set(result[k]) for k in ("entries", "declined", "failed")]
    assert set.union(*groups) == set(words)
    assert sum(len(g) for g in groups) == len(words)


# ── what is left to do ───────────────────────────────────────────────────────


def result(entries=(), declined=(), failed=None):
    return {
        "entries": {w: [entry(w)] for w in entries},
        "declined": {w: {"declined": "not_a_word"} for w in declined},
        "failed": failed or {},
    }


def test_nothing_done_yet_means_every_word_is_pending_in_order():
    state = plan(["ক", "খ", "ক"], [])
    assert state == {"done": [], "pending": ["ক", "খ"], "given_up": {}}


def test_words_with_entries_or_declined_are_done():
    state = plan(["ক", "খ", "গ"], [result(entries=["ক"], declined=["খ"])])
    assert state["done"] == ["ক", "খ"] and state["pending"] == ["গ"]


def test_a_failed_word_is_retried_once_after_the_new_words_then_given_up():
    words = ["ক", "খ", "গ"]
    once = [result(failed={"ক": "not answered"})]
    assert plan(words, once)["pending"] == ["খ", "গ", "ক"]  # retry goes last
    assert plan(words, once)["given_up"] == {}

    twice = once + [result(entries=["খ"], failed={"ক": "empty meaning"})]
    state = plan(words, twice)
    assert state["pending"] == ["গ"]
    assert state["given_up"] == {"ক": "empty meaning"}  # the last reason


def test_a_retry_that_succeeds_makes_the_word_done():
    results = [result(failed={"ক": "not answered"}), result(entries=["ক"])]
    assert plan(["ক"], results) == {"done": ["ক"], "pending": [], "given_up": {}}


def test_combine_gives_word_to_entries_sorted_by_word():
    merged = combine([result(entries=["মধু"], declined=["খ"]), result(entries=["কলা"])])
    assert list(merged) == ["কলা", "মধু"]
    assert merged["কলা"][0]["word"] == "কলা"


def test_only_http_4xx_errors_stop_a_run():
    class ApiError(Exception):
        def __init__(self, code):
            self.code = code

    assert [be.is_fatal(ApiError(c)) for c in (401, 402, 403, 429)] == [True] * 4
    assert [be.is_fatal(ApiError(c)) for c in (500, 503)] == [False, False]
    assert be.is_fatal(TimeoutError("slow")) is False


# ── the prompt template ──────────────────────────────────────────────────────


def json_blocks(text):
    return [json.loads(b) for b in re.findall(r"```json\n(.*?)\n```", text, re.S)]


def test_the_template_names_every_key_rule_and_decline_kind():
    for key in be.KEYS:
        assert f"- `{key}`:" in PROMPT
    for kind in be.DECLINE_KINDS:
        assert f'"declined": "{kind}"' in PROMPT
    for n in (1, 2, 3, 4):
        assert f"RULE {n}" in PROMPT
    assert PROMPT.count("✗ BAD") == 4 and PROMPT.count("✓ GOOD") == 4
    assert "EXACTLY as given" in PROMPT


def test_the_dictionary_examples_in_the_template_pass_every_check():
    examples, declines = json_blocks(PROMPT)
    words = list(dict.fromkeys(e["word"] for e in examples))
    checked = check(examples, words)
    assert checked["failed"] == {} and checked["declined"] == {}
    assert [
        e for w in words for e in checked["entries"][w]
    ] == examples  # nothing altered
    sizes = [len(checked["entries"][w]) for w in words]
    assert 4 <= len(words) <= 6 and sum(n >= 3 for n in sizes) >= 2
    assert all(e["synonyms"] for e in examples)
    assert any(e["antonyms"] for e in examples)

    declined = check(declines, [d["word"] for d in declines])
    assert declined["failed"] == {} and len(declined["declined"]) == len(declines)
    assert {d["declined"] for d in declines} == set(be.DECLINE_KINDS)
