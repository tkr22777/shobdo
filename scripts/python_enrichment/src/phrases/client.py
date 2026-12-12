"""Client for the Phrases API (writes need ADMIN).

Writes go through the REST API like every other write (scripts/README.md, data access policy).
For a LOCAL backend the client signs its own ADMIN session with the secret that backend runs with
(SHOBDO_SESSION_SECRET; see word_client/session.py). It refuses any other host.
"""

import requests

from word_client.session import admin_cookie_header


class PhraseExists(Exception):
    """409: an ACTIVE phrase with the same text is stored."""


class PhraseAPIError(Exception):
    def __init__(self, status: int, body: str):
        super().__init__(f"{status}: {body[:300]}")
        self.status = status


class PhraseClient:
    def __init__(self, base_url: str, session_secret: str, timeout: int = 30):
        cookie = admin_cookie_header(base_url, session_secret, "USR-phrase-loader")
        self.base_url = base_url.rstrip("/")
        self.timeout = timeout
        self._session = requests.Session()
        self._session.headers.update(
            {
                "Content-Type": "application/json",
                "Accept": "application/json",
                "Cookie": cookie,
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
