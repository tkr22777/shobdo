"""End-to-end runs of the two scripts' main() with a fake Gemini: no network, no DB."""

import json
import sys

import pytest

from discovery import generate_prefix_sets, query_prefix_sets

# size 2 -> ranges: [""..কলা) অক অকচ | [কলা..মধু) কলা কলি | [মধু..) মধু মাছ
WORDS = ["অক", "অকচ", "কলা", "কলি", "মধু", "মাছ"]


def entry(word, meaning="অর্থ", **fields):
    return {"word": word, "meaning": meaning, **fields}


def words_in(entries):
    return [e["word"] for e in entries]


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
    files = sorted((tmp_path / "missing").glob("*/*/range_*.json"))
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


def test_each_range_gets_its_own_file_with_cleaned_entries(tmp_path, monkeypatch):
    sets_file = generate(tmp_path, monkeypatch)
    answers = {
        0: [
            entry("অতি"),
            entry("কলিম"),
            entry("অক"),
            entry("অতি"),
            None,
        ],  # "অক" exists; dup; junk
        1: [entry("কলিম", "অন্য"), entry("শব্দ")],
    }
    monkeypatch.setattr(
        query_prefix_sets,
        "query_set",
        lambda client, s: (s["index"], answers.get(s["index"], [])),
    )
    query(tmp_path, monkeypatch, sets_file)

    files = range_files(tmp_path)
    assert sorted(files) == ["range_0000.json", "range_0001.json", "range_0002.json"]
    assert words_in(files["range_0000.json"]) == ["অতি", "কলিম"]
    assert words_in(files["range_0001.json"]) == ["কলিম", "শব্দ"]
    assert files["range_0002.json"] == []  # queried, nothing missing
    assert set(files["range_0000.json"][0]) == {
        "word", "meaning", "part_of_speech", "example_sentence", "synonyms", "antonyms",
    }  # fmt: skip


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
        query_prefix_sets, "query_set", lambda client, s: (s["index"], [entry("অতি")])
    )
    query(tmp_path, monkeypatch, sets_file)
    assert words_in(range_files(tmp_path)["range_0001.json"]) == ["অতি"]


def test_a_different_layout_never_reuses_old_files(tmp_path, monkeypatch):
    monkeypatch.setattr(
        query_prefix_sets, "query_set", lambda client, s: (s["index"], [])
    )
    query(tmp_path, monkeypatch, generate(tmp_path, monkeypatch, size=2))
    query(tmp_path, monkeypatch, generate(tmp_path, monkeypatch, size=3))
    folders = [d for d in (tmp_path / "missing").iterdir() if d.is_dir()]
    assert len(folders) == 2
    assert sorted(len(list(d.glob("*/range_*.json"))) for d in folders) == [2, 3]


def test_combine_gives_word_to_entries_map_in_upload_format(tmp_path, monkeypatch):
    sets_file = generate(tmp_path, monkeypatch)
    answers = {
        0: [entry("শব্দ"), entry("কলিম", "এক")],
        1: [entry("কলিম", "এক"), entry("কলিম", "দুই"), entry("অতি")],
        2: [],
    }
    monkeypatch.setattr(
        query_prefix_sets,
        "query_set",
        lambda client, s: (s["index"], answers[s["index"]]),
    )
    query(tmp_path, monkeypatch, sets_file)

    def must_not_run(client, s):
        raise AssertionError("Gemini called during --combine")

    monkeypatch.setattr(query_prefix_sets, "query_set", must_not_run)
    combined = tmp_path / "all.json"
    query(tmp_path, monkeypatch, sets_file, "--combine", "--combined", str(combined))

    merged = json.loads(combined.read_text(encoding="utf-8"))
    assert list(merged) == ["অতি", "কলিম", "শব্দ"]
    assert [e["meaning"] for e in merged["কলিম"]] == ["এক", "দুই"]


def test_non_array_answer_is_a_failure_not_a_file(monkeypatch):
    s = {"index": 7, "words": ["ক"], "range_start": "", "range_end": None}
    monkeypatch.setattr(
        query_prefix_sets, "ask_json", lambda c, sys_p, usr_p: '{"word": "x"}'
    )
    assert query_prefix_sets.query_set(object(), s) == (7, None)

    answer = json.dumps([entry("অতি")], ensure_ascii=False)
    monkeypatch.setattr(query_prefix_sets, "ask_json", lambda c, sys_p, usr_p: answer)
    assert query_prefix_sets.query_set(object(), s) == (7, [entry("অতি")])


def test_parallelism_doubles_after_a_clean_batch_up_to_the_ceiling():
    assert query_prefix_sets.next_workers(10, failed=0, max_workers=40) == 20
    assert query_prefix_sets.next_workers(20, failed=0, max_workers=40) == 40
    assert query_prefix_sets.next_workers(40, failed=0, max_workers=40) == 40


def test_parallelism_halves_after_a_batch_with_failures_but_never_below_one():
    assert query_prefix_sets.next_workers(40, failed=1, max_workers=40) == 20
    assert query_prefix_sets.next_workers(1, failed=3, max_workers=40) == 1


def test_the_raw_answer_is_saved_next_to_the_cleaned_one(tmp_path, monkeypatch):
    sets_file = generate(tmp_path, monkeypatch)
    answer = [
        entry("অক"),
        entry("অতি"),
        None,
    ]  # "অক" exists, None is junk: both survive in raw only
    monkeypatch.setattr(
        query_prefix_sets,
        "query_set",
        lambda client, s: (s["index"], answer if s["index"] == 0 else []),
    )
    query(tmp_path, monkeypatch, sets_file)

    raw_files = sorted((tmp_path / "missing").glob("*/*/raw/range_*.json"))
    assert [f.name for f in raw_files] == [
        "range_0000.json",
        "range_0001.json",
        "range_0002.json",
    ]
    assert json.loads(raw_files[0].read_text(encoding="utf-8")) == answer
    assert words_in(range_files(tmp_path)["range_0000.json"]) == ["অতি"]  # cleaned


def test_the_ramp_up_runs_every_range_exactly_once(tmp_path, monkeypatch):
    sets_file = generate(
        tmp_path, monkeypatch, words=[f"শব্দ{i:02d}" for i in range(30)], size=1
    )
    asked = []

    def record(client, s):
        asked.append(s["index"])
        return s["index"], []

    monkeypatch.setattr(query_prefix_sets, "query_set", record)
    query(tmp_path, monkeypatch, sets_file, "--threads", "1", "--max-threads", "8")
    assert sorted(asked) == list(
        range(30)
    )  # batches of 1, 2, 4, 8, ... cover everything once
    assert len(range_files(tmp_path)) == 30


def test_each_model_writes_to_its_own_folder_and_done_ranges_are_skipped_by_any_model(
    tmp_path, monkeypatch
):
    sets_file = generate(tmp_path, monkeypatch)
    asked = []

    def record(client, s):
        asked.append(s["index"])
        return s["index"], [entry(f"নতুন{s['index']}")]

    monkeypatch.setattr(query_prefix_sets, "query_set", record)

    monkeypatch.setattr(query_prefix_sets.settings, "GEMINI_MODEL", "model-a")
    query(tmp_path, monkeypatch, sets_file, "--limit", "2")
    assert sorted(asked) == [0, 1]

    asked.clear()
    monkeypatch.setattr(query_prefix_sets.settings, "GEMINI_MODEL", "model-b")
    query(tmp_path, monkeypatch, sets_file)
    assert asked == [2]  # ranges 0 and 1 were done by model-a

    folders = sorted(p.name for p in (tmp_path / "missing").glob("*/*") if p.is_dir())
    assert folders == ["model-a", "model-b"]

    combined = tmp_path / "all.json"  # --combine merges every model's files
    query(tmp_path, monkeypatch, sets_file, "--combine", "--combined", str(combined))
    assert list(json.loads(combined.read_text(encoding="utf-8"))) == [
        "নতুন0",
        "নতুন1",
        "নতুন2",
    ]
