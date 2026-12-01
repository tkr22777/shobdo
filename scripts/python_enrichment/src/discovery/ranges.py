"""discovery/ranges.py — gap-free word ranges for LLM gap discovery (pure logic, no I/O).

Words are NFC-normalised and compared by Unicode code point (plain ``str`` order).
NFC matters because ড় ঢ় য় can be stored precomposed (U+09DC/09DD/09DF) or as base
letter + nukta (U+09BC); NFC maps both to the same string.

Ranges are half-open: range i is [start_i, start_{i+1}). The first starts at ""
and the last has no upper end (None), so every string is in exactly one range.
Gemini is asked about each range separately; answers are cleaned per range and
merged afterwards.
"""

import hashlib
import unicodedata


def normalize_word(word: str) -> str:
    return unicodedata.normalize("NFC", word).strip()


def prepare_words(words: list[str]) -> list[str]:
    """Normalise, drop empties, de-duplicate, sort by code point."""
    return sorted({n for n in map(normalize_word, words) if n})


def build_ranges(ordered: list[str], set_size: int) -> list[dict]:
    """Cut prepare_words() output into contiguous half-open ranges of <= set_size words."""
    chunks = [ordered[i : i + set_size] for i in range(0, len(ordered), set_size)]
    return [
        {
            "index": i,
            "range_start": "" if i == 0 else chunk[0],  # inclusive
            "range_end": chunks[i + 1][0] if i + 1 < len(chunks) else None,  # exclusive
            "words": chunk,
        }
        for i, chunk in enumerate(chunks)
    ]


_TEXT_FIELDS = ("meaning", "part_of_speech", "example_sentence")


def _normalized_list(values, word: str) -> list[str]:
    """NFC strings only, no empties, no duplicates, never the word itself."""
    items = (normalize_word(v) for v in values if isinstance(v, str))
    return list(dict.fromkeys(v for v in items if v and v != word))


def clean_entries(raw: list, existing: set[str]) -> list[dict]:
    """Normalise one LLM answer (a list of entry dicts, one per meaning).

    Drops anything that is not a dict with a word and a meaning, words already in
    the dictionary (*existing*) and repeated (word, meaning) pairs; NFC-normalises
    every string. Returns entries with exactly the keys word, meaning,
    part_of_speech, example_sentence, synonyms, antonyms.
    """
    cleaned: dict[tuple[str, str], dict] = {}
    for e in raw:
        if not isinstance(e, dict) or not isinstance(e.get("word"), str):
            continue
        word = normalize_word(e["word"])
        fields = {
            k: normalize_word(e[k]) if isinstance(e.get(k), str) else ""
            for k in _TEXT_FIELDS
        }
        if not word or not fields["meaning"] or word in existing:
            continue
        cleaned.setdefault(
            (word, fields["meaning"]),
            {
                "word": word,
                **fields,
                "synonyms": _normalized_list(e.get("synonyms") or [], word),
                "antonyms": _normalized_list(e.get("antonyms") or [], word),
            },
        )
    return list(cleaned.values())


def merge_entries(lists: list[list[dict]]) -> dict[str, list[dict]]:
    """Combine several cleaned answers into {word: [entries]} (the upload format),
    sorted by word, with repeated (word, meaning) pairs dropped."""
    merged: dict[str, dict[str, dict]] = {}
    for entries in lists:
        for e in entries:
            merged.setdefault(e["word"], {}).setdefault(e["meaning"], e)
    return {w: list(merged[w].values()) for w in sorted(merged)}


def boundaries_fingerprint(boundaries: list[str]) -> str:
    """Changes whenever the range layout changes."""
    return hashlib.sha256("\n".join(boundaries).encode("utf-8")).hexdigest()[:16]
