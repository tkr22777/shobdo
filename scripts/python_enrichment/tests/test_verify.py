import json
import random
import sys

import pytest

from discovery import verify, verify_words
from discovery.verify import (
    build_items,
    build_user_prompt,
    make_fake,
    parse_verdicts,
    summarize,
)

DICTIONARY = [
    "আকাশ",
    "আকাশগঙ্গা",
    "বাতাস",
    "বাতাসে হাওয়া",
    "পাহাড়িয়া",
    "সমুদ্রতীর",
    "নদীর ঘাট",
    "জলপ্রপাত",
] * 3


# ── make_fake / build_items ───────────────────────────────────────────────────


def test_fake_differs_by_one_letter_and_is_not_a_known_word():
    rng = random.Random(1)
    for word in ["আকাশগঙ্গা", "সমুদ্রতীর", "জলপ্রপাত"]:
        fake = make_fake(word, rng, known=set(DICTIONARY))
        assert fake and fake != word and len(fake) == len(word)
        assert sum(a != b for a, b in zip(word, fake)) == 1
        assert fake not in DICTIONARY


def test_fake_gives_up_on_words_with_nothing_to_corrupt():
    assert make_fake("আ", random.Random(1), known=set()) is None


def test_items_hold_candidates_and_controls_shuffled_but_reproducible():
    cands = [f"প্রার্থী{i}" for i in range(20)]
    known = set(DICTIONARY) | set(cands)
    a = build_items(cands, DICTIONARY, known, n_real=3, n_fake=4, seed=5)
    b = build_items(cands, DICTIONARY, known, n_real=3, n_fake=4, seed=5)
    assert a == b  # same seed, same batch (resume-safe)
    assert [i["control"] for i in a].count(None) == 20
    assert [i["control"] for i in a].count("real") == 3
    assert [i["control"] for i in a].count("fake") == 4
    assert all(i["word"] in DICTIONARY for i in a if i["control"] == "real")
    assert all(i["word"] not in known for i in a if i["control"] == "fake")
    assert [i["word"] for i in a][:20] != cands  # shuffled in with the controls


# ── prompt / parse_verdicts / summarize ──────────────────────────────────────


def test_prompt_lists_every_verdict_and_numbers_the_candidates():
    for v in verify.VERDICTS:
        assert v in verify.SYSTEM_PROMPT
    assert build_user_prompt(["ক", "খ"]) == "Candidates:\n1. ক\n2. খ"


def test_verdicts_match_the_asked_words_and_clean_the_fields():
    raw = json.dumps(
        [
            {
                "word": "খ",
                "verdict": "invented",
                "confidence": "high",
                "gloss": "",
                "correct": "",
            },
            {
                "word": "ক",
                "verdict": "real",
                "confidence": "high",
                "gloss": " অর্থ ",
                "correct": "",
            },
            {"word": "গ", "verdict": "weird", "confidence": "??"},
        ],
        ensure_ascii=False,
    )
    out = parse_verdicts(raw, ["ক", "খ", "গ", "ঘ"])
    assert [v["verdict"] for v in out] == [
        "real",
        "invented",
        "unsure",
        "missing",
    ]  # asked order
    assert out[0]["gloss"] == "অর্থ" and out[2]["confidence"] == ""


@pytest.mark.parametrize("raw", ["", "not json", '{"word": "ক"}', None])
def test_unusable_answers_mark_everything_missing(raw):
    assert [v["verdict"] for v in parse_verdicts(raw, ["ক", "খ"])] == [
        "missing",
        "missing",
    ]


def test_summary_counts_per_model_and_control_group():
    batch = {
        "model": "m1",
        "items": [
            {"word": "ক", "control": None},
            {"word": "খ", "control": "real"},
            {"word": "গ", "control": "fake"},
        ],
        "verdicts": [{"verdict": "invented"}, {"verdict": "real"}, {"verdict": "real"}],
    }
    s = summarize([batch])
    assert (
        s["m1"] == {"invented": 1}
        and s["control:real"] == {"real": 1}
        and s["control:fake"] == {"real": 1}
    )


# ── the script: candidates json, batches, resume, retry ──────────────────────


def entry(word):
    return {"word": word, "meaning": "অর্থ"}


@pytest.fixture
def workspace(tmp_path, monkeypatch):
    from discovery.ranges import boundaries_fingerprint

    sets = [{"index": 0, "range_start": "", "range_end": None, "words": DICTIONARY}]
    sets_file = tmp_path / "sets.json"
    sets_file.write_text(
        json.dumps({"sets": sets}, ensure_ascii=False), encoding="utf-8"
    )
    layout = tmp_path / "missing" / boundaries_fingerprint([""])
    for model, words in {
        "model-a": ["নতুন১", "নতুন২", "নতুন৩"],
        "model-b": ["নতুন৪"],
    }.items():
        (layout / model).mkdir(parents=True)
        (layout / model / "range_0000.json").write_text(
            json.dumps([entry(w) for w in words], ensure_ascii=False), encoding="utf-8"
        )
    monkeypatch.setattr(verify_words, "make_client", lambda: object())

    def run(*extra):
        argv = ["x", "--sets-file", str(sets_file), "--missing-dir", str(tmp_path / "missing"),
                "--candidates", str(tmp_path / "cand.json"), "--out-dir", str(tmp_path / "verify"),
                "--batch-size", "2", "--controls", "1", "--threads", "2", *extra]  # fmt: skip
        monkeypatch.setattr(sys, "argv", argv)
        verify_words.main()

    return tmp_path, run


def answer_all_real(client, system_prompt, user_prompt):
    words = [line.split(". ", 1)[1] for line in user_prompt.splitlines()[1:]]
    return json.dumps(
        [{"word": w, "verdict": "real", "confidence": "high"} for w in words],
        ensure_ascii=False,
    )


def test_candidates_json_lists_each_models_words(workspace, monkeypatch):
    tmp, run = workspace
    monkeypatch.setattr(verify_words, "ask_json", answer_all_real)
    run()
    cand = json.loads((tmp / "cand.json").read_text(encoding="utf-8"))
    assert cand == {"model-a": ["নতুন১", "নতুন২", "নতুন৩"], "model-b": ["নতুন৪"]}


def test_batches_are_saved_per_model_with_controls_and_skipped_on_rerun(
    workspace, monkeypatch
):
    tmp, run = workspace
    calls = []

    def ask(client, system_prompt, user_prompt):
        calls.append(user_prompt)
        return answer_all_real(client, system_prompt, user_prompt)

    monkeypatch.setattr(verify_words, "ask_json", ask)
    run()
    files = sorted(
        p.relative_to(tmp / "verify").as_posix()
        for p in (tmp / "verify").glob("*/batch_*.json")
    )
    assert files == [
        "model-a/batch_0000.json",
        "model-a/batch_0001.json",
        "model-b/batch_0000.json",
    ]
    batch = json.loads(
        (tmp / "verify/model-a/batch_0000.json").read_text(encoding="utf-8")
    )
    assert len(batch["items"]) == 2 + 2  # 2 candidates + 1 real + 1 fake control
    assert len(batch["verdicts"]) == len(batch["items"])

    calls.clear()
    run()
    assert calls == []  # everything already verified


def test_incomplete_answer_is_not_saved_and_is_retried(workspace, monkeypatch):
    tmp, run = workspace
    monkeypatch.setattr(
        verify_words, "ask_json", lambda c, s, u: "[]"
    )  # answers nothing
    run()
    assert list((tmp / "verify").glob("*/batch_*.json")) == []

    monkeypatch.setattr(verify_words, "ask_json", answer_all_real)
    run()
    assert len(list((tmp / "verify").glob("*/batch_*.json"))) == 3


def test_report_prints_a_row_per_group(workspace, monkeypatch, capsys):
    tmp, run = workspace
    monkeypatch.setattr(verify_words, "ask_json", answer_all_real)
    run()
    run("--report")
    out = capsys.readouterr().out
    assert (
        "model-a" in out
        and "model-b" in out
        and "control:fake" in out
        and "control:real" in out
    )


def test_changing_the_batch_size_never_verifies_a_word_twice(workspace, monkeypatch):
    tmp, run = workspace
    monkeypatch.setattr(verify_words, "ask_json", answer_all_real)
    run("--limit", "1")  # one batch of 2 (model-a's first two words)
    run("--batch-size", "3")  # the rest, in bigger batches

    judged = [
        i["word"]
        for f in sorted((tmp / "verify").glob("*/batch_*.json"))
        for i in json.loads(f.read_text(encoding="utf-8"))["items"]
        if i["control"] is None
    ]
    assert sorted(judged) == ["নতুন১", "নতুন২", "নতুন৩", "নতুন৪"]  # each exactly once
    names = sorted(p.name for p in (tmp / "verify/model-a").glob("batch_*.json"))
    assert names == ["batch_0000.json", "batch_0001.json"]  # numbering continues


# ── --words-file: verify any word list ───────────────────────────────────────


def verdict(word, verdict="real", confidence="high"):
    return {"word": word, "verdict": verdict, "confidence": confidence}


def test_accepted_means_real_with_high_or_medium_confidence():
    verdicts = [
        verdict("ক"),
        verdict("খ", confidence="medium"),
        verdict("গ", confidence="low"),
        verdict("ঘ", "invented"),
        {"word": "ঙ", "verdict": "missing"},
    ]
    assert verify.accepted_words(verdicts) == {"ক", "খ"}


@pytest.fixture
def word_list(workspace):
    tmp, run = workspace
    items = ["নতুন১", {"token": "নতুন২", "context": "ক"}, {"word": "নতুন৩"}, "পুরনো", "আগের"]  # fmt: skip
    words_file = tmp / "words.json"
    words_file.write_text(json.dumps(items, ensure_ascii=False), encoding="utf-8")
    earlier = {
        "items": [
            {"word": "পুরনো", "control": None},
            {"word": "নতুন১", "control": "real"},
            {"word": "আগের", "control": None},
        ],
        "verdicts": [
            verdict("পুরনো", "invented"),
            verdict("নতুন১", "invented"),
            verdict("আগের"),
        ],
    }  # judged before; "নতুন১" was only a control there, so it does not count
    (tmp / "old" / "model-x").mkdir(parents=True)
    (tmp / "old" / "model-x" / "batch_0000.json").write_text(
        json.dumps(earlier, ensure_ascii=False), encoding="utf-8"
    )

    def run_list(*extra):
        run("--words-file", str(words_file), "--label", "mine",
            "--reuse-dir", str(tmp / "old"), *extra)  # fmt: skip

    return tmp, run_list, items


def test_a_word_list_is_verified_under_its_label_without_sending_reused_words(
    word_list, monkeypatch
):
    tmp, run_list, _ = word_list
    sent = []

    def ask(client, system_prompt, user_prompt):
        sent.append(user_prompt)
        return answer_all_real(client, system_prompt, user_prompt)

    monkeypatch.setattr(verify_words, "ask_json", ask)
    run_list()
    files = sorted((tmp / "verify").glob("*/batch_*.json"))
    assert [f.parent.name for f in files] == ["mine", "mine"]  # 3 words, 2 per batch
    judged = [
        i["word"]
        for f in files
        for i in json.loads(f.read_text(encoding="utf-8"))["items"]
        if i["control"] is None
    ]
    assert sorted(judged) == ["নতুন১", "নতুন২", "নতুন৩"]
    assert "পুরনো" not in "".join(sent)  # judged earlier: not sent again
    assert "আগের" not in "".join(sent)
    assert not (tmp / "cand.json").exists()  # the models' candidates file is untouched

    sent.clear()
    run_list()
    assert sent == []  # resumable like the normal mode


def test_accepted_file_keeps_the_items_judged_real_here_or_earlier(
    word_list, monkeypatch
):
    tmp, run_list, items = word_list

    def ask(client, system_prompt, user_prompt):
        words = [line.split(". ", 1)[1] for line in user_prompt.splitlines()[1:]]
        kinds = {"নতুন৩": "inflected"}
        return json.dumps(
            [verdict(w, kinds.get(w, "real")) for w in words], ensure_ascii=False
        )

    monkeypatch.setattr(verify_words, "ask_json", ask)
    run_list()

    run_list("--accepted", str(tmp / "accepted.json"))
    accepted = json.loads((tmp / "accepted.json").read_text(encoding="utf-8"))
    # নতুন৩ inflected, পুরনো invented earlier, আগের real earlier; objects kept as given
    assert accepted == [items[0], items[1], "আগের"]


def test_writing_the_accepted_list_never_calls_the_api(word_list, monkeypatch):
    tmp, run_list, _ = word_list
    sent = []
    monkeypatch.setattr(
        verify_words, "ask_json", lambda c, s, u: sent.append(u) or "[]"
    )
    run_list("--accepted", str(tmp / "accepted.json"))  # nothing verified yet
    assert sent == []
    accepted = json.loads((tmp / "accepted.json").read_text(encoding="utf-8"))
    assert accepted == ["আগের"]  # only the word judged real earlier
