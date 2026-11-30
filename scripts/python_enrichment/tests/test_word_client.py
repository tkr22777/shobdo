import pytest

from word_client.client import WordClient, WordNotFoundError


@pytest.fixture
def client():
    with WordClient("http://localhost:0") as c:
        yield c


def test_get_or_create_returns_the_existing_word_without_creating(client, monkeypatch):
    calls = []

    def post(path, body):
        calls.append(path)
        return {"id": "WD-1", "spelling": body["spelling"]}

    monkeypatch.setattr(client, "_post", post)
    assert client.get_or_create("আম")["id"] == "WD-1"
    assert calls == ["/api/v1/words/postget"]


def test_get_or_create_creates_the_word_when_postget_says_not_found(
    client, monkeypatch
):
    calls = []

    def post(path, body):
        calls.append(path)
        if path.endswith("postget"):
            raise WordNotFoundError("404")
        return {"id": "WD-2", "spelling": body["spelling"]}

    monkeypatch.setattr(client, "_post", post)
    assert client.get_or_create("নতুন")["id"] == "WD-2"
    assert calls == ["/api/v1/words/postget", "/api/v1/words"]


def test_get_or_create_does_not_swallow_other_errors(client, monkeypatch):
    def post(path, body):
        raise RuntimeError("server down")

    monkeypatch.setattr(client, "_post", post)
    with pytest.raises(RuntimeError):
        client.get_or_create("আম")
