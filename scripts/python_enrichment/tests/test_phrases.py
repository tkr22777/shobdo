import hashlib
import hmac

import pytest

from phrases import client as pc
from phrases import load as pl
from phrases import transform as pt
from word_client import session as ws


def entry(**over):
    base = {
        "text": " অমাবস্যার চাঁদ ",
        "kind": "idiom",
        "meanings": [{"text": "দুর্লভ বস্তু", "source": "bn.wiktionary"}, {"text": "দুর্লভ বস্তু", "source": "x"}, {"text": " "}],
        "literal_meaning": "অমাবস্যার রাতের চাঁদ",
        "examples": [{"text": "উদাহরণ", "source": "a"}, {"text": "উদাহরণ", "source": "b"}],
        "variants": ["অমাবস্যার চাঁদ", "ডুমুরের ফুল"],
        "sources": [{"source": "bn.wiktionary", "url": "u1", "license": "CC BY-SA 4.0"}, {"source": "bangla-bagdhara", "url": "u2", "license": "CC BY-SA 4.0"}],
        "flags": [],
    }  # fmt: skip
    base.update(over)
    return base


def test_payload_is_clean_and_in_api_shape():
    p = pt.to_payload(entry())
    assert p["text"] == "অমাবস্যার চাঁদ"
    assert p["kind"] == "IDIOM"
    assert p["meanings"] == [
        {"text": "দুর্লভ বস্তু", "source": "bn.wiktionary"}
    ]  # repeats and blanks dropped
    assert p["examples"] == ["উদাহরণ"]
    assert p["variants"] == ["ডুমুরের ফুল"]  # not the text itself
    assert p["sources"][1] == {
        "name": "bangla-bagdhara",
        "url": "u2",
        "license": "CC BY-SA 4.0",
    }


@pytest.mark.parametrize(
    "over, reason",
    [
        ({"flags": ["single_word"]}, "flagged: single_word"),
        ({"meanings": []}, "no meaning"),
        ({"sources": [{"source": "a"}]}, "fewer than 2 sources"),
        ({"text": "hello"}, "not Bengali"),
        ({"kind": "slang"}, "unknown kind"),
    ],
)
def test_left_out_with_a_reason(over, reason):
    assert pt.reason_to_leave_out(entry(**over)) == reason


def test_meanings_are_capped():
    many = [{"text": f"অর্থ {i}"} for i in range(10)]
    assert len(pt.to_payload(entry(meanings=many))["meanings"]) == pt.MAX_MEANINGS


def test_session_cookie_is_play_25_format():
    cookie = ws.play_session_cookie({"userId": "U 1", "userRole": "ADMIN"}, "secret")
    signature, encoded = cookie.split("-", 1)
    assert encoded == "userId=U+1&userRole=ADMIN"
    assert signature == hmac.new(b"secret", encoded.encode(), hashlib.sha1).hexdigest()


@pytest.mark.parametrize(
    "url", ["https://www.shobdo.info", "http://10.0.0.5:9000", "http://example.com"]
)
def test_client_refuses_any_non_local_backend(url):
    with pytest.raises(ValueError):
        pc.PhraseClient(url, "secret")


class FakeClient:
    def __init__(self, existing=(), fail=()):
        self.existing, self.fail, self.created = set(existing), set(fail), []

    def create(self, payload):
        if payload["text"] in self.fail:
            raise RuntimeError("boom")
        if payload["text"] in self.existing:
            raise pc.PhraseExists(payload["text"])
        self.created.append(payload["text"])
        return {"id": f"PHR-{len(self.created)}"}


def test_load_skips_done_counts_exists_and_keeps_failures_for_a_rerun():
    payloads = [{"text": t} for t in ["ক", "খ", "গ", "ঘ"]]
    progress = {"ক": "PHR-old"}
    saved = []
    counts = pl.load(
        payloads,
        FakeClient(existing={"খ"}, fail={"ঘ"}),
        progress,
        saved.append,
        threads=1,
    )
    assert counts == {"created": 1, "exists": 1, "failed": 1, "skipped": 1}
    assert (
        progress["খ"] == "exists"
        and progress["গ"].startswith("PHR-")
        and "ঘ" not in progress
    )
    assert saved  # progress was written


def test_word_client_signs_an_admin_session_only_when_given_the_secret(monkeypatch):
    from src.word_client.client import WordClient

    monkeypatch.delenv(ws.SECRET_ENV, raising=False)
    assert "Cookie" not in WordClient("http://localhost:9000")._session.headers
    cookie = WordClient("http://localhost:9000", session_secret="s")._session.headers[
        "Cookie"
    ]
    assert cookie.startswith("PLAY_SESSION=") and "userRole=ADMIN" in cookie
    monkeypatch.setenv(ws.SECRET_ENV, "s")
    assert "Cookie" in WordClient("http://127.0.0.1:9000")._session.headers
    with pytest.raises(ValueError):
        WordClient("https://www.shobdo.info")  # never sign for a remote backend
