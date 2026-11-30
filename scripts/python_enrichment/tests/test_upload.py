import pytest

from generation import upload_missing_entries as up
from word_client.client import WordClientError

ENTRIES = [
    {"meaning": "এক", "part_of_speech": "বিশেষ্য", "example_sentence": "ক।", "synonyms": [], "antonyms": []},
    {"meaning": "দুই", "part_of_speech": "বিশেষ্য", "example_sentence": "খ।", "synonyms": ["স"], "antonyms": []},
]  # fmt: skip


class FakeClient:
    """Stands in for the API. `existing` meanings are already stored; adds append to `added`."""

    def __init__(
        self,
        existing_meanings=(),
        fail_times=0,
        fail_for=None,
        saves_before_failing=False,
    ):
        self.existing = list(existing_meanings)
        self.added, self.calls = [], 0
        self.fail_times, self.fail_for = fail_times, fail_for
        self.saves_before_failing = saves_before_failing

    def get_or_create(self, word):
        stored = self.existing + self.added
        return {
            "id": "WD-1",
            "meanings": {f"M{i}": {"text": t} for i, t in enumerate(stored)},
        }

    def add_meaning(self, word_id, meaning):
        self.calls += 1
        if self.fail_for in (None, meaning["text"]) and self.calls <= self.fail_times:
            if self.saves_before_failing:
                self.added.append(meaning["text"])  # stored, then the answer timed out
            raise WordClientError("HTTP 500: Timeout while receiving message")
        self.added.append(meaning["text"])


@pytest.fixture(autouse=True)
def no_sleep(monkeypatch):
    monkeypatch.setattr(up.time, "sleep", lambda s: None)


def test_every_meaning_is_added_to_a_new_word():
    client = FakeClient()
    assert up.upload_word(client, "শব্দ", ENTRIES) == ("শব্দ", True)
    assert client.added == ["এক", "দুই"]


def test_meanings_the_word_already_has_are_not_added_again():
    client = FakeClient(existing_meanings=["এক"])
    assert up.upload_word(client, "শব্দ", ENTRIES) == ("শব্দ", True)
    assert client.added == ["দুই"]


def test_a_meaning_that_fails_is_retried_and_then_succeeds():
    client = FakeClient(fail_times=2)  # the first two calls time out
    assert up.upload_word(client, "শব্দ", ENTRIES) == ("শব্দ", True)
    assert client.added == ["এক", "দুই"]


def test_a_meaning_that_keeps_failing_makes_the_word_unsuccessful():
    client = FakeClient(fail_times=99, fail_for="দুই")
    word, ok = up.upload_word(client, "শব্দ", ENTRIES, attempts=3)
    assert ok is False  # so it is not recorded as uploaded and gets retried next run
    assert client.added == ["এক"]  # the good meaning is still stored


def test_failure_to_create_the_word_is_reported():
    class Broken:
        def get_or_create(self, word):
            raise WordClientError("down")

    assert up.upload_word(Broken(), "শব্দ", ENTRIES) == ("শব্দ", False)


def test_a_meaning_saved_before_the_error_is_not_added_a_second_time():
    client = FakeClient(
        fail_times=1, saves_before_failing=True
    )  # first add: saved, then times out
    assert up.upload_word(client, "শব্দ", ENTRIES) == ("শব্দ", True)
    assert sorted(client.added) == ["এক", "দুই"]  # each exactly once
