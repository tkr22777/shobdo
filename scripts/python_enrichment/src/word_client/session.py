"""A signed ADMIN session for writing through the API of a LOCAL backend.

Word and phrase writes need ADMIN, taken from Play's signed session cookie. A script cannot sign in with
Google, so for a local backend it signs the session itself with the secret that backend runs with
(SHOBDO_SESSION_SECRET), the way Play 2.5 does. Any host other than localhost is refused.
"""

import hashlib
import hmac
from urllib.parse import quote_plus, urlparse

LOCAL_HOSTS = {"localhost", "127.0.0.1"}
SESSION_COOKIE = "PLAY_SESSION"
SECRET_ENV = "SHOBDO_SESSION_SECRET"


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


def admin_cookie_header(base_url: str, secret: str, user_id: str) -> str:
    """The Cookie header value. Sent as a header: the cookie jar does not send cookies for "localhost"."""
    require_local(base_url)
    if not secret:
        raise ValueError(f"{SECRET_ENV} is empty")
    cookie = play_session_cookie({"userId": user_id, "userRole": "ADMIN"}, secret)
    return f"{SESSION_COOKIE}={cookie}"
