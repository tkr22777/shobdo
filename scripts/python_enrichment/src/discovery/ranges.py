"""discovery/ranges.py — gap-free word ranges for LLM gap discovery (pure logic, no I/O).

Words are NFC-normalised and compared by Unicode code point (plain ``str`` order).
NFC matters because ড় ঢ় য় can be stored precomposed (U+09DC/09DD/09DF) or as base
letter + nukta (U+09BC); NFC maps both to the same string.

Ranges are half-open: range i is [start_i, start_{i+1}). The first starts at ""
and the last has no upper end (None), so every string is in exactly one range.
"""

import bisect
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


def locate_range(boundaries: list[str], word: str) -> int:
    """Index of the range containing *word*; boundaries are the ranges' range_start values."""
    return bisect.bisect_right(boundaries, word) - 1


def route_suggestions(
    raw: list, boundaries: list[str], existing: set[str], seen: set[str]
) -> dict[int, list[str]]:
    """New words from an LLM answer, grouped by the range each one belongs to.

    Drops non-strings, words already in the dictionary (*existing*) and words
    already suggested (*seen*, updated in place).
    """
    routed: dict[int, list[str]] = {}
    for w in raw:
        if not isinstance(w, str):
            continue
        word = normalize_word(w)
        if not word or word in existing or word in seen:
            continue
        seen.add(word)
        routed.setdefault(locate_range(boundaries, word), []).append(word)
    return routed


def boundaries_fingerprint(boundaries: list[str]) -> str:
    """Changes whenever the range layout changes."""
    return hashlib.sha256("\n".join(boundaries).encode("utf-8")).hexdigest()[:16]
