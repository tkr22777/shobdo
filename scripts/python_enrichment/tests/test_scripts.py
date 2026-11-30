"""End-to-end runs of the two scripts' main() with a fake Gemini: no network, no DB."""

import json
import sys

import pytest

from discovery import generate_prefix_sets, query_prefix_sets

# size 2 -> ranges: [""..কলা) অক অকচ | [কলা..মধু) কলা কলি | [মধু..) মধু মাছ
WORDS = ["অক", "অকচ", "কলা", "কলি", "মধু", "মাছ"]


def run(module, monkeypatch, *argv):
    monkeypatch.setattr(sys, "argv", ["script", *argv])
    module.main()


def generate(tmp_path, monkeypatch, words=WORDS, size=2):
    words_file = tmp_path / "words.json"
    words_file.write_text(json.dumps(words, ensure_ascii=False), encoding="utf-8")
    sets_file = tmp_path / "sets.json"
    args = ["--source", "file", "--words-file", str(words_file)]
    run(
        generate_prefix_sets,
        monkeypatch,
        *args,
        "--set-size",
        str(size),
        "--out",
        str(sets_file),
    )
    return sets_file


def query(tmp_path, monkeypatch, sets_file, *extra):
    args = ["--sets-file", str(sets_file), "--out-dir", str(tmp_path / "missing")]
    run(query_prefix_sets, monkeypatch, *args, *extra)


def range_files(tmp_path):
    """{file name: content} for every per-range file, whatever the layout folder is."""
    files = sorted((tmp_path / "missing").glob("*/range_*.json"))
    return {f.name: json.loads(f.read_text(encoding="utf-8")) for f in files}


@pytest.fixture(autouse=True)
def no_real_gemini(monkeypatch):
    monkeypatch.setattr(query_prefix_sets, "make_client", lambda: object())


def test_generate_writes_complete_ranges(tmp_path, monkeypatch):
    data = json.loads(generate(tmp_path, monkeypatch).read_text(encoding="utf-8"))
    sets = data["sets"]
    assert data["meta"]["total_words"] == len(WORDS)
    assert [s["range_start"] for s in sets] == ["", "কলা", "মধু"]
    assert [s["range_end"] for s in sets] == ["কলা", "মধু", None]
    assert [w for s in sets for w in s["words"]] == sorted(WORDS)


def test_each_range_gets_its_own_file_with_a_cleaned_array(tmp_path, monkeypatch):
    sets_file = generate(tmp_path, monkeypatch)
    answers = {
        0: ["অতি", "কলিম", "অক", "অতি", None],  # "অক" exists; duplicate; junk
        1: ["কলিম", "শব্দ"],
    }
    monkeypatch.setattr(
        query_prefix_sets,
        "query_set",
        lambda client, s: (s["index"], answers.get(s["index"], [])),
    )
    query(tmp_path, monkeypatch, sets_file)

    assert range_files(tmp_path) == {
        "range_0000.json": ["অতি", "কলিম"],
        "range_0001.json": ["কলিম", "শব্দ"],
        "range_0002.json": [],  # queried, nothing missing
    }


def test_rerun_skips_ranges_that_have_a_file(tmp_path, monkeypatch):
    sets_file = generate(tmp_path, monkeypatch)
    asked = []

    def record(client, s):
        asked.append(s["index"])
        return s["index"], []

    monkeypatch.setattr(query_prefix_sets, "query_set", record)
    query(tmp_path, monkeypatch, sets_file, "--limit", "2")
    assert sorted(asked) == [0, 1]

    asked.clear()
    query(tmp_path, monkeypatch, sets_file)
    assert asked == [2]  # only the range without a file


def test_failed_range_gets_no_file_and_is_retried(tmp_path, monkeypatch):
    sets_file = generate(tmp_path, monkeypatch)
    monkeypatch.setattr(
        query_prefix_sets,
        "query_set",
        lambda client, s: (s["index"], None if s["index"] == 1 else []),
    )
    query(tmp_path, monkeypatch, sets_file)
    assert sorted(range_files(tmp_path)) == ["range_0000.json", "range_0002.json"]

    monkeypatch.setattr(
        query_prefix_sets, "query_set", lambda client, s: (s["index"], ["অতি"])
    )
    query(tmp_path, monkeypatch, sets_file)
    assert range_files(tmp_path)["range_0001.json"] == ["অতি"]


def test_a_different_layout_never_reuses_old_files(tmp_path, monkeypatch):
    monkeypatch.setattr(
        query_prefix_sets, "query_set", lambda client, s: (s["index"], [])
    )
    query(tmp_path, monkeypatch, generate(tmp_path, monkeypatch, size=2))
    query(tmp_path, monkeypatch, generate(tmp_path, monkeypatch, size=3))
    folders = [d for d in (tmp_path / "missing").iterdir() if d.is_dir()]
    assert len(folders) == 2
    assert sorted(len(list(d.glob("range_*.json"))) for d in folders) == [2, 3]


def test_combine_merges_all_range_files_into_one_sorted_unique_array(
    tmp_path, monkeypatch
):
    sets_file = generate(tmp_path, monkeypatch)
    answers = {0: ["শব্দ", "কলিম"], 1: ["কলিম", "অতি"], 2: []}
    monkeypatch.setattr(
        query_prefix_sets,
        "query_set",
        lambda client, s: (s["index"], answers[s["index"]]),
    )
    query(tmp_path, monkeypatch, sets_file)

    # --combine must not call Gemini
    def must_not_run(client, s):
        raise AssertionError("Gemini called during --combine")

    monkeypatch.setattr(query_prefix_sets, "query_set", must_not_run)
    combined = tmp_path / "all.json"
    query(tmp_path, monkeypatch, sets_file, "--combine", "--combined", str(combined))
    assert json.loads(combined.read_text(encoding="utf-8")) == ["অতি", "কলিম", "শব্দ"]


def test_non_array_answer_is_a_failure_not_a_file(tmp_path, monkeypatch):
    # query_set itself: an object where an array is required is treated as a failed range.
    monkeypatch.setattr(
        query_prefix_sets, "ask_json", lambda c, sys_p, usr_p: '{"suggested": ["x"]}'
    )
    index, words = query_prefix_sets.query_set(
        object(), {"index": 7, "words": ["ক"], "range_start": "", "range_end": None}
    )
    assert (index, words) == (7, None)

    monkeypatch.setattr(
        query_prefix_sets, "ask_json", lambda c, sys_p, usr_p: '["অতি", "কমল"]'
    )
    assert query_prefix_sets.query_set(
        object(), {"index": 7, "words": ["ক"], "range_start": "", "range_end": None}
    ) == (7, ["অতি", "কমল"])
