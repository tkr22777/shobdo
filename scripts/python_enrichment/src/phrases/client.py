"""Client for the Phrases API (writes need ADMIN).

Writes go through the REST API like every other write (scripts/README.md, data access policy).
For a LOCAL backend the client signs its own ADMIN session with the secret that backend runs with
(SHOBDO_SESSION_SECRET), the way Play 2.5 signs its session cookie. It refuses any other host.
"""

import hashlib
import hmac
from urllib.parse import quote_plus, urlparse

import requests

LOCAL_HOSTS = {"localhost", "127.0.0.1"}
SESSION_COOKIE = "PLAY_SESSION"


class PhraseExists(Exception):
    """409: an ACTIVE phrase with the same text is stored."""


class PhraseAPIError(Exception):
    def __init__(self, status: int, body: str):
        super().__init__(f"{status}: {body[:300]}")
        self.status = status


def play_session_cookie(data: dict[str, str], secret: str) -> str:
    """Play 2.5 session cookie value: HMAC-SHA1(secret, encoded) in hex, '-', then the encoded pairs."""
    encoded = "&".join(f"{quote_plus(k)}={quote_plus(v)}" for k, v in data.items())
    signature = hmac.new(
        secret.encode("utf-8"), encoded.encode("utf-8"), hashlib.sha1
    ).hexdigest()
    return f"{signature}-{encoded}"


def require_local(base_url: str) -> None:
    host = urlparse(base_url).hostname
    if host not in LOCAL_HOSTS:
        raise ValueError(
            f"refusing {base_url}: the signed admin session is for a local backend only"
        )


class PhraseClient:
    def __init__(self, base_url: str, session_secret: str, timeout: int = 30):
        require_local(base_url)
        if not session_secret:
            raise ValueError("the session secret is empty")
        self.base_url = base_url.rstrip("/")
        self.timeout = timeout
        self._session = requests.Session()
        cookie = play_session_cookie(
            {"userId": "USR-phrase-loader", "userRole": "ADMIN"}, session_secret
        )
        # a header, not the cookie jar: the jar does not send cookies set for the host "localhost"
        self._session.headers.update(
            {
                "Content-Type": "application/json",
                "Accept": "application/json",
                "Cookie": f"{SESSION_COOKIE}={cookie}",
            }
        )

    def create(self, payload: dict) -> dict:
        resp = self._session.post(
            f"{self.base_url}/api/v1/phrases", json=payload, timeout=self.timeout
        )
        if resp.status_code == 409:
            raise PhraseExists(payload.get("text", ""))
        if resp.status_code != 201:
            raise PhraseAPIError(resp.status_code, resp.text)
        return resp.json()

    def delete(self, phrase_id: str) -> None:
        resp = self._session.delete(
            f"{self.base_url}/api/v1/phrases/{phrase_id}", timeout=self.timeout
        )
        if not resp.ok:
            raise PhraseAPIError(resp.status_code, resp.text)

    def count(self, kind: str | None = None) -> int:
        params = {"kind": kind} if kind else {}
        resp = self._session.get(
            f"{self.base_url}/api/v1/phrases/count", params=params, timeout=self.timeout
        )
        if not resp.ok:
            raise PhraseAPIError(resp.status_code, resp.text)
        return resp.json()["count"]
