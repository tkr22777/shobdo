"""generation/batch_entries.py — dictionary entries for many words per request
(pure logic, no I/O, no network).

The model answers a batch of words with one JSON list: an entry object per meaning, or a
decline object for a word that should get no entry. Every answer is checked here in code;
a word that fails a check is asked once more in a later batch, then left out.
"""

import json
import re
import unicodedata

KEYS = (
    "word",
    "meaning",
    "part_of_speech",
    "example_sentence",
    "synonyms",
    "antonyms",
)
DECLINE_KINDS = ("not_a_word", "inflected")
MAX_ATTEMPTS = 2  # the first request plus one retry
FATAL_HTTP_CODES = range(400, 500)  # auth, credit, quota, bad request: stop the run

_BENGALI = "ঀ-৿‌‍"  # letters and signs, plus the two joiners
_RELATIONS = {"synonym": "synonym of", "antonym": "antonym of"}


def nfc(text: str) -> str:
    return unicodedata.normalize("NFC", text).strip()


def word_of(item) -> str:
    """A words-file item is a word, or an object with "word" (or "token")."""
    if isinstance(item, str):
        return nfc(item)
    return nfc(item.get("word") or item.get("token") or "")


def split_batches(words: list, size: int) -> list[list]:
    return [words[i : i + size] for i in range(0, len(words), size)]


def describe_context(item) -> str:
    """Where the dictionary already uses the word ("" when the item has no context).
    Context is a string, or {"entry", "field", "text"} as in the candidates file."""
    context = item.get("context") if isinstance(item, dict) else None
    if isinstance(context, str):
        return nfc(context)
    if not isinstance(context, dict):
        return ""
    word, text = word_of(item), nfc(context.get("text") or "")
    entry, field = nfc(context.get("entry") or ""), context.get("field")
    where = f'{_RELATIONS.get(field, f"in the {field} of")} "{entry}"' if entry else ""
    quote = f'"{text}"' if text and text not in (word, entry) else ""
    return ": ".join(part for part in (where, quote) if part)


def build_user_message(items: list) -> str:
    lines = [f"Words ({len(items)}):"]
    for n, item in enumerate(items, 1):
        context = describe_context(item)
        lines.append(f"{n}. {word_of(item)}" + (f" | {context}" if context else ""))
    return "\n".join(lines)


def contains_word(sentence: str, word: str) -> bool:
    """True when *word* stands in *sentence* exactly: not as part of a longer word, so an
    added ending (আয়ুর for আয়ু) does not count."""
    pattern = f"(?<![{_BENGALI}]){re.escape(nfc(word))}(?![{_BENGALI}])"
    return re.search(pattern, nfc(sentence)) is not None


def foreign_letters(text: str) -> str:
    """The letters in *text* that are not Bangla (Latin, Devanagari, ...)."""
    return "".join(
        ch
        for ch in text
        if unicodedata.category(ch)[0] in "LM" and not re.match(f"[{_BENGALI}]", ch)
    )


class CheckError(ValueError):
    pass


def _clean_list(values, word: str) -> list[str]:
    """NFC, no empties, no repeats, never the word itself."""
    items = (nfc(v) for v in values)
    return list(dict.fromkeys(v for v in items if v and v != word))


def check_entry(item: dict, word: str) -> dict:
    """One meaning of *word*, cleaned (NFC everywhere). Raises CheckError with the reason."""
    if set(item) != set(KEYS):
        odd = sorted(set(item) ^ set(KEYS))
        raise CheckError(f"wrong keys: {', '.join(odd)}")
    for key in ("meaning", "part_of_speech", "example_sentence"):
        if not isinstance(item[key], str):
            raise CheckError(f"{key} is not text")
    for key in ("synonyms", "antonyms"):
        values = item[key]
        if not isinstance(values, list) or not all(isinstance(v, str) for v in values):
            raise CheckError(f"{key} is not a list of text")
    entry = {
        "word": word,
        "meaning": nfc(item["meaning"]),
        "part_of_speech": nfc(item["part_of_speech"]),
        "example_sentence": nfc(item["example_sentence"]),
        "synonyms": _clean_list(item["synonyms"], word),
        "antonyms": _clean_list(item["antonyms"], word),
    }
    if not entry["meaning"]:
        raise CheckError("empty meaning")
    if word in entry["meaning"]:
        raise CheckError("meaning contains the word")
    if not entry["part_of_speech"]:
        raise CheckError("empty part_of_speech")
    if not contains_word(entry["example_sentence"], word):
        raise CheckError("example sentence does not contain the word exactly")
    for key in ("meaning", "part_of_speech", "synonyms", "antonyms"):
        value = entry[key]
        if foreign_letters(value if isinstance(value, str) else " ".join(value)):
            raise CheckError(f"non-Bangla letters in {key}")
    return entry


def check_decline(item: dict, word: str) -> dict:
    kind = item.get("declined")
    root = nfc(item["root"]) if isinstance(item.get("root"), str) else ""
    reason = nfc(item["reason"]) if isinstance(item.get("reason"), str) else ""
    if kind not in DECLINE_KINDS:
        raise CheckError("unknown kind of decline")
    if kind == "inflected" and (not root or root == word):
        raise CheckError("declined as inflected without a root")
    return {"declined": kind, "root": root, "reason": reason}


def check_answer(raw: str, words: list[str]) -> dict:
    """Sort every requested word into exactly one of
    {"entries": {word: [entry, ...]}, "declined": {word: {...}}, "failed": {word: reason}}.
    """
    result = {"entries": {}, "declined": {}, "failed": {}}
    try:
        data = json.loads(raw)
    except (TypeError, ValueError):
        data = None
    if not isinstance(data, list):
        result["failed"] = {w: "answer is not a JSON list" for w in words}
        return result

    asked = {nfc(w): w for w in words}
    answers: dict[str, list[dict]] = {}
    for item in data:
        if isinstance(item, dict) and isinstance(item.get("word"), str):
            word = asked.get(nfc(item["word"]))
            if word is not None:  # anything else was not requested: ignored
                answers.setdefault(word, []).append(item)

    for word in words:
        items = answers.get(word)
        if not items:
            result["failed"][word] = "not answered"
            continue
        try:
            declines = [i for i in items if "declined" in i]
            if declines and len(declines) < len(items):
                raise CheckError("both declined and given entries")
            if declines:
                result["declined"][word] = check_decline(declines[0], nfc(word))
                continue
            entries: dict[str, dict] = {}
            for item in items:
                entry = check_entry(item, nfc(word))
                entries.setdefault(entry["meaning"], entry)  # repeated meaning: once
            result["entries"][word] = list(entries.values())
        except CheckError as e:
            result["failed"][word] = str(e)
    return result


def plan(words: list[str], results: list[dict], max_attempts: int = MAX_ATTEMPTS):
    """What is left to do, given the checked results so far (oldest first).

    Returns {"done": words with entries or declined, "pending": words still to ask (new
    words first, then retries), "given_up": {word: last reason} after max_attempts}."""
    done: set[str] = set()
    reasons: dict[str, list[str]] = {}
    for r in results:
        done |= set(r["entries"]) | set(r["declined"])
        for word, reason in r["failed"].items():
            reasons.setdefault(word, []).append(reason)
    open_words = [w for w in dict.fromkeys(words) if w not in done]
    fresh = [w for w in open_words if w not in reasons]
    retry = [w for w in open_words if 0 < len(reasons.get(w, [])) < max_attempts]
    given_up = {
        w: reasons[w][-1] for w in open_words if len(reasons.get(w, [])) >= max_attempts
    }
    return {
        "done": [w for w in dict.fromkeys(words) if w in done],
        "pending": fresh + retry,
        "given_up": given_up,
    }


def combine(results: list[dict]) -> dict[str, list[dict]]:
    """{word: [entry, ...]} sorted by word: the shape upload_missing_entries.py reads."""
    merged: dict[str, list[dict]] = {}
    for r in results:
        for word, entries in r["entries"].items():
            merged.setdefault(word, entries)
    return {w: merged[w] for w in sorted(merged)}


def is_fatal(error: Exception) -> bool:
    """An error that another request would only repeat (HTTP 4xx: key, credit, quota)."""
    return getattr(error, "code", None) in FATAL_HTTP_CODES
