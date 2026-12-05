"""Runs of generate_entries_batch.main() with a fake Gemini: no network, no DB."""

import fcntl
import json
import sys

import pytest

from generation import generate_entries_batch as gen

WORDS = ["কলা", "মধু", "নদী", "বন", "পাখি"]


def entry(word, meaning="একটি অর্থ"):
    return {
        "word": word,
        "meaning": meaning,
        "part_of_speech": "বিশেষ্য",
        "example_sentence": f"এই {word} খুব চেনা।",
        "synonyms": [],
        "antonyms": [],
    }


def asked_words(user_prompt):
    lines = user_prompt.splitlines()[1:]
    return [line.split(". ", 1)[1].split(" | ")[0] for line in lines]


class FakeGemini:
    """Answers every word with one good entry, except what `answers` overrides:
    {word: list of answer objects} (an empty list leaves the word unanswered)."""

    def __init__(self, answers=None, error=None):
        self.answers, self.error = answers or {}, error
        self.calls, self.prompts = [], []

    def __call__(self, client, system_prompt, user_prompt):
        words = asked_words(user_prompt)
        self.calls.append(words)
        self.prompts.append((system_prompt, user_prompt))
        if self.error:
            raise self.error
        items = [o for w in words for o in self.answers.get(w, [entry(w)])]
        return json.dumps(items, ensure_ascii=False), {"total_tokens": 42}


@pytest.fixture
def workspace(tmp_path, monkeypatch):
    words_file = tmp_path / "words.json"
    words_file.write_text(json.dumps(WORDS, ensure_ascii=False), encoding="utf-8")
    monkeypatch.setattr(gen, "make_client", lambda: object())

    def run(fake, *extra):
        monkeypatch.setattr(gen, "ask_json_with_usage", fake)
        argv = ["x", "--words-file", str(words_file), "--out-dir", str(tmp_path / "out"),
                "--batch-size", "2", "--workers", "1", "--max-workers", "1", *extra]  # fmt: skip
        monkeypatch.setattr(sys, "argv", argv)
        gen.main()
        return fake

    return tmp_path, run


def batch_files(tmp_path):
    files = sorted((tmp_path / "out").glob("batch_*.json"))
    return [json.loads(f.read_text(encoding="utf-8")) for f in files]


def read(tmp_path, name):
    return json.loads((tmp_path / "out" / name).read_text(encoding="utf-8"))


def test_each_request_gets_a_file_with_words_raw_answer_and_checked_result(workspace):
    tmp, run = workspace
    fake = run(FakeGemini())
    assert fake.calls == [["কলা", "মধু"], ["নদী", "বন"], ["পাখি"]]
    batches = batch_files(tmp)
    assert [b["batch"] for b in batches] == [0, 1, 2]
    first = batches[0]
    assert first["words"] == ["কলা", "মধু"]
    assert json.loads(first["raw"]) == [entry("কলা"), entry("মধু")]
    assert list(first["result"]["entries"]) == ["কলা", "মধু"]
    assert first["usage"] == {"total_tokens": 42} and first["seconds"] >= 0


def test_the_template_file_is_the_system_prompt_and_contexts_reach_the_model(
    workspace,
):
    tmp, run = workspace
    items = [
        {"word": "কলা", "context": {"entry": "ফল", "field": "synonym", "text": "কলা"}}
    ]
    (tmp / "words.json").write_text(
        json.dumps(items, ensure_ascii=False), encoding="utf-8"
    )
    prompt_file = tmp / "prompt.md"
    prompt_file.write_text("নিয়ম", encoding="utf-8")
    fake = run(FakeGemini(), "--prompt-file", str(prompt_file))
    assert fake.prompts == [("নিয়ম", 'Words (1):\n1. কলা | synonym of "ফল"')]

    default = run(FakeGemini(), "--out-dir", str(tmp / "other"))  # the real template
    assert gen.PROMPT_FILE.name == "entry_batch_prompt.md"
    assert default.prompts[0][0] == gen.PROMPT_FILE.read_text(encoding="utf-8")
    assert "## Examples from the dictionary" in default.prompts[0][0]


def test_a_rerun_asks_nothing_for_finished_words(workspace):
    tmp, run = workspace
    run(FakeGemini())
    assert run(FakeGemini()).calls == []
    assert len(batch_files(tmp)) == 3


def test_limit_caps_the_requests_and_the_next_run_continues(workspace):
    tmp, run = workspace
    assert run(FakeGemini(), "--limit", "2").calls == [["কলা", "মধু"], ["নদী", "বন"]]
    assert run(FakeGemini()).calls == [["পাখি"]]
    assert [b["batch"] for b in batch_files(tmp)] == [0, 1, 2]  # numbering continues


def test_a_word_that_fails_a_check_is_retried_once_then_left_out_with_the_reason(
    workspace,
):
    tmp, run = workspace
    bad = {"মধু": [entry("মধু", meaning="honey")], "বন": []}
    fake = run(FakeGemini(bad))
    assert fake.calls == [["কলা", "মধু"], ["নদী", "বন"], ["পাখি", "মধু"], ["বন"]]
    assert sum("মধু" in c for c in fake.calls) == 2  # first try + one retry

    assert run(FakeGemini()).calls == []  # given up: never asked again
    run(FakeGemini(), "--combine")
    assert list(read(tmp, "entries.json")) == ["কলা", "নদী", "পাখি"]
    assert read(tmp, "left_out.json")["failed"] == {
        "মধু": "non-Bangla letters in meaning",
        "বন": "not answered",
    }


def test_a_retry_that_passes_is_kept(workspace):
    tmp, run = workspace
    fake = FakeGemini({"মধু": []})
    run(fake, "--limit", "1")
    fake.answers = {}
    run(fake)
    run(fake, "--combine")
    assert "মধু" in read(tmp, "entries.json")
    assert read(tmp, "left_out.json")["failed"] == {}


def test_declined_words_are_recorded_not_turned_into_entries(workspace):
    tmp, run = workspace
    decline = {"word": "মধু", "declined": "inflected", "root": "মধ", "reason": "ending"}
    fake = run(FakeGemini({"মধু": [decline]}))
    assert sum("মধু" in c for c in fake.calls) == 1  # not asked again
    run(fake, "--combine")
    assert "মধু" not in read(tmp, "entries.json")
    assert read(tmp, "left_out.json")["declined"] == {
        "মধু": {"declined": "inflected", "root": "মধ", "reason": "ending"}
    }


def test_combine_writes_the_upload_shape_and_calls_no_api(workspace):
    tmp, run = workspace
    run(FakeGemini({"কলা": [entry("কলা", "এক"), entry("কলা", "দুই")]}))

    assert run(FakeGemini(), "--combine").calls == []
    merged = read(tmp, "entries.json")
    assert list(merged) == sorted(WORDS)
    assert [e["meaning"] for e in merged["কলা"]] == ["এক", "দুই"]
    assert set(merged["কলা"][0]) == {
        "word", "meaning", "part_of_speech", "example_sentence", "synonyms", "antonyms",
    }  # fmt: skip


def test_combine_of_an_unfinished_run_asks_nothing_and_lists_what_is_pending(
    workspace,
):
    tmp, run = workspace
    run(FakeGemini(), "--limit", "1")
    assert run(FakeGemini(), "--combine").calls == []
    assert list(read(tmp, "entries.json")) == ["কলা", "মধু"]
    assert read(tmp, "left_out.json")["pending"] == ["নদী", "বন", "পাখি"]


def test_a_request_that_errors_writes_no_file_and_is_retried_next_run(workspace):
    tmp, run = workspace
    fake = run(FakeGemini(error=TimeoutError("slow")))
    assert fake.calls == [["কলা", "মধু"], ["নদী", "বন"], ["পাখি"]]  # each once: no loop
    assert batch_files(tmp) == []

    assert len(run(FakeGemini()).calls) == 3
    run(FakeGemini(), "--combine")
    assert list(read(tmp, "entries.json")) == sorted(WORDS)
    assert read(tmp, "left_out.json")["failed"] == {}  # an error is not a failed check


def test_a_quota_or_auth_error_stops_the_run_at_once(workspace):
    tmp, run = workspace

    class ApiError(Exception):
        code = 429

    fake = FakeGemini(error=ApiError("quota"))
    with pytest.raises(SystemExit) as stop:
        run(fake)
    assert stop.value.code == 1
    assert fake.calls == [["কলা", "মধু"]]  # nothing sent after the refusal
    assert batch_files(tmp) == []


def test_a_half_written_file_from_a_crash_is_ignored(workspace):
    tmp, run = workspace
    (tmp / "out").mkdir()
    (tmp / "out" / "batch_0000.tmp").write_text('{"batch": 0, "wor', encoding="utf-8")
    assert len(run(FakeGemini()).calls) == 3
    assert [b["batch"] for b in batch_files(tmp)] == [0, 1, 2]
    assert not list((tmp / "out").glob("*.tmp"))  # replaced by the finished file


def test_a_second_run_on_the_same_folder_refuses_to_start(workspace):
    tmp, run = workspace
    (tmp / "out").mkdir()
    with open(tmp / "out" / ".lock", "w") as held:
        fcntl.flock(held, fcntl.LOCK_EX | fcntl.LOCK_NB)
        fake = FakeGemini()
        with pytest.raises(SystemExit):
            run(fake)
        assert fake.calls == []
    assert len(run(FakeGemini()).calls) == 3  # free again once the first run ends


def test_parallel_rounds_ask_every_word_exactly_once(workspace):
    tmp, run = workspace
    words = [f"শব্দ{i:02d}" for i in range(23)]
    (tmp / "words.json").write_text(
        json.dumps(words, ensure_ascii=False), encoding="utf-8"
    )
    fake = run(FakeGemini(), "--workers", "2", "--max-workers", "4")
    assert sorted(w for call in fake.calls for w in call) == words
    assert sorted(b["batch"] for b in batch_files(tmp)) == list(range(12))
