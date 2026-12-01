import pytest

from discovery.ranges import (
    boundaries_fingerprint,
    build_ranges,
    clean_entries,
    merge_entries,
    prepare_words,
)

# Real dictionary words, including the awkward cases: a suffix entry starting with "-",
# multi-word phrases, hyphenated entries, and a word that appears in two Unicode forms.
PRECOMPOSED_RA = "ছাড়া"  # ছাড়া with precomposed ড় (U+09DC)
DECOMPOSED_RA = "ছাড়া"  # ছাড়া as ড + nukta (U+09A1 U+09BC)
WORDS = [
    "-মান", "অক", "অকচ", "অকথ্য", "আম", "আম গাছ", "ইট", "কলা", "জ্বালা-মুখ",
    "জ্বালাই", "জ্বালাচ্ছে", "জ্বালাত", "জ্বালাতন", "জ্বালানি তেল", "শব্দ", "হাত",
    PRECOMPOSED_RA, DECOMPOSED_RA,
]  # fmt: skip


def in_range(word, start, end):
    return word >= start and (end is None or word < end)


# ── prepare_words ─────────────────────────────────────────────────────────────


def test_unicode_forms_of_the_same_word_collapse():
    assert PRECOMPOSED_RA != DECOMPOSED_RA
    assert len(prepare_words([PRECOMPOSED_RA, DECOMPOSED_RA])) == 1


def test_output_is_nfc_composed_vowel_signs_are_kept_whole():
    split_form = "ক\u09c7\u09be"  # ক + ে + া
    composed = "ক\u09cb"  # ক + ো
    assert prepare_words([split_form, composed]) == [composed]


def test_prepare_words_dedupes_strips_drops_empty_and_sorts_by_code_point():
    out = prepare_words(["কলা", " আম ", "আম", "", "   ", "-মান"])
    assert out == ["-মান", "আম", "কলা"]  # "-" sorts before Bangla letters


def test_nothing_is_filtered_out():
    out = prepare_words(WORDS)
    assert "-মান" in out and "আম গাছ" in out and "জ্বালা-মুখ" in out


# ── build_ranges: the partition must be complete ─────────────────────────────


@pytest.mark.parametrize("set_size", [1, 2, 3, 5, 100])
def test_ranges_partition_the_space_with_no_gaps_or_overlaps(set_size):
    ordered = prepare_words(WORDS)
    sets = build_ranges(ordered, set_size)

    assert sets[0]["range_start"] == ""
    assert sets[-1]["range_end"] is None
    for a, b in zip(sets, sets[1:]):
        assert a["range_end"] == b["range_start"]  # each end is the next start
        assert a["range_start"] < b["range_start"]

    assert [w for s in sets for w in s["words"]] == ordered  # nothing lost, in order
    assert all(1 <= len(s["words"]) <= set_size for s in sets)
    for s in sets:  # every word sits inside its own range
        assert all(in_range(w, s["range_start"], s["range_end"]) for w in s["words"])


def test_any_string_lands_in_exactly_one_range():
    sets = build_ranges(prepare_words(WORDS), 3)
    probes = [
        "",
        "!",
        "-",
        "অ",
        "অকচ",
        "অকচক",
        "জ্বালাচ্ছেঅ",
        "জ্বালাতক",
        "হাতঅ",
        "\U0010ffff",
    ]
    for p in probes:
        hits = [
            s["index"] for s in sets if in_range(p, s["range_start"], s["range_end"])
        ]
        assert len(hits) == 1


def test_word_between_two_chunks_is_covered():
    # With the old design (range end = last word of the chunk) this gap belonged to no range.
    sets = build_ranges(prepare_words(WORDS), 5)
    for a, b in zip(sets, sets[1:]):
        gap_word = a["words"][-1] + "\x00"  # the smallest string above a's last word
        assert a["words"][-1] < gap_word < b["words"][0]
        owners = [
            s["index"]
            for s in sets
            if in_range(gap_word, s["range_start"], s["range_end"])
        ]
        assert owners == [a["index"]]


def test_empty_input_and_oversized_set_size():
    assert build_ranges([], 150) == []
    only = build_ranges(["ক", "খ"], 150)
    assert (
        len(only) == 1 and only[0]["range_start"] == "" and only[0]["range_end"] is None
    )


# ── clean_entries / merge_entries ─────────────────────────────────────────────


def entry(word, meaning="অর্থ", **fields):
    return {"word": word, "meaning": meaning, **fields}


def test_clean_entry_has_exactly_the_upload_keys():
    raw = [
        entry(
            "মামি",
            "মামার পত্নী",
            part_of_speech="বিশেষ্য",
            example_sentence="আমার মামি।",
        )
    ]
    assert clean_entries(raw, set()) == [
        {
            "word": "মামি",
            "meaning": "মামার পত্নী",
            "part_of_speech": "বিশেষ্য",
            "example_sentence": "আমার মামি।",
            "synonyms": [],
            "antonyms": [],
        }
    ]


def test_existing_words_are_dropped_even_in_a_different_unicode_form():
    existing = set(prepare_words([PRECOMPOSED_RA]))
    out = clean_entries([entry(DECOMPOSED_RA), entry("কমল")], existing)
    assert [e["word"] for e in out] == ["কমল"]


def test_every_string_is_nfc_normalised():
    split, composed = "ক\u09c7\u09be", "ক\u09cb"  # ক + ে + া  vs  ক + ো
    other_split, other_composed = "খ\u09c7\u09be", "খ\u09cb"
    out = clean_entries(
        [entry(split, split, synonyms=[other_split], example_sentence=split)], set()
    )[0]
    assert out["word"] == out["meaning"] == out["example_sentence"] == composed
    assert out["synonyms"] == [other_composed]


def test_same_word_and_meaning_is_kept_once_but_other_meanings_stay():
    raw = [
        entry("মামি", "ক"),
        entry("মামি", "খ"),
        entry("মামি", "ক", example_sentence="x"),
    ]
    assert [e["meaning"] for e in clean_entries(raw, set())] == ["ক", "খ"]


def test_synonyms_and_antonyms_are_cleaned():
    raw = [entry("শব", synonyms=["মৃতদেহ", "মৃতদেহ", "", None, 5, "শব"], antonyms=None)]
    out = clean_entries(raw, set())[0]
    assert out["synonyms"] == ["মৃতদেহ"]  # deduped, junk and the word itself removed
    assert out["antonyms"] == []


def test_junk_entries_are_ignored():
    raw = [
        None,
        "মামি",
        5,
        {},
        {"word": "ক"},
        entry("  "),
        entry("খ", meaning=" "),
        entry("গ", meaning=3),
    ]
    assert clean_entries(raw, set()) == []


def test_empty_answer_gives_empty_list():
    assert clean_entries([], {"আম"}) == []


def test_merge_groups_by_word_sorted_with_each_meaning_once():
    a = [entry("শব্দ", "১"), entry("কমল", "ক")]
    b = [entry("অতি", "ই"), entry("কমল", "ক"), entry("কমল", "খ")]
    merged = merge_entries([a, b, []])
    assert list(merged) == ["অতি", "কমল", "শব্দ"]  # code-point order
    assert [e["meaning"] for e in merged["কমল"]] == ["ক", "খ"]


# ── fingerprint ───────────────────────────────────────────────────────────────


def test_fingerprint_changes_with_the_layout_only():
    ordered = prepare_words(WORDS)
    a = [s["range_start"] for s in build_ranges(ordered, 3)]
    b = [s["range_start"] for s in build_ranges(ordered, 4)]
    assert boundaries_fingerprint(a) == boundaries_fingerprint(list(a))
    assert boundaries_fingerprint(a) != boundaries_fingerprint(b)
