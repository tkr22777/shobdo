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


def query(tmp_path, monkeypatch, sets_file):
    run(
        query_prefix_sets,
        monkeypatch,
        *["--sets-file", str(sets_file)],
        *[
            "--out",
            str(tmp_path / "found.json"),
            "--progress",
            str(tmp_path / "progress.json"),
        ],
    )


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


def test_query_routes_suggestions_to_their_true_range_and_resumes(
    tmp_path, monkeypatch
):
    sets_file = generate(tmp_path, monkeypatch)

    # Range 0 is asked, but Gemini also names words that belong to ranges 1 and 2,
    # one existing word ("অক"), and a duplicate.
    answers = {0: ["অতি", "কলিম", "শব্দ", "অক", "অতি"]}
    monkeypatch.setattr(
        query_prefix_sets,
        "query_set",
        lambda client, s: (s["index"], answers.get(s["index"], [])),
    )
    query(tmp_path, monkeypatch, sets_file)

    found = json.loads((tmp_path / "found.json").read_text(encoding="utf-8"))
    assert found["routed"] == {"0": ["অতি"], "1": ["কলিম"], "2": ["শব্দ"]}
    assert json.loads((tmp_path / "progress.json").read_text()) == [0, 1, 2]

    # A second run has nothing left to ask.
    def must_not_run(client, s):
        raise AssertionError("range queried again")

    monkeypatch.setattr(query_prefix_sets, "query_set", must_not_run)
    query(tmp_path, monkeypatch, sets_file)


def test_failed_range_is_not_marked_done(tmp_path, monkeypatch):
    sets_file = generate(tmp_path, monkeypatch)
    monkeypatch.setattr(
        query_prefix_sets,
        "query_set",
        lambda client, s: (s["index"], None if s["index"] == 1 else []),
    )
    query(tmp_path, monkeypatch, sets_file)
    assert json.loads((tmp_path / "progress.json").read_text()) == [0, 2]


def test_changed_ranges_are_refused(tmp_path, monkeypatch):
    monkeypatch.setattr(
        query_prefix_sets, "query_set", lambda client, s: (s["index"], [])
    )
    query(tmp_path, monkeypatch, generate(tmp_path, monkeypatch, size=2))
    with pytest.raises(SystemExit):
        query(tmp_path, monkeypatch, generate(tmp_path, monkeypatch, size=3))
