"""discovery/ranges.py — gap-free word ranges for LLM gap discovery.

Ordering and encoding
---------------------
Every word is normalised to Unicode NFC and compared as a plain Python ``str``,
i.e. by Unicode code point (identical to UTF-8 byte order). That gives one fixed,
total order that the code can enforce exactly. It is not a linguistic collation:
a hyphen or space sorts before any Bangla letter, and conjuncts sort by their
code points. NFC matters because ড় ঢ় য় can be stored precomposed (U+09DC/09DD/09DF)
or as base letter + nukta (U+09BC); NFC maps both to the same string.

Ranges
------
Ranges are half-open and contiguous: range *i* is ``[start_i, start_{i+1})``.
The first range starts at ``""`` (below every word) and the last has no upper end
(``None``), so every possible string falls in exactly one range — no gaps, no
overlaps, nothing filtered out.
"""

from __future__ import annotations

import bisect
import hashlib
import json
import os
import unicodedata


def normalize_word(word: str) -> str:
    """NFC-normalise and strip surrounding whitespace."""
    return unicodedata.normalize("NFC", word).strip()


def prepare_words(words: list[str]) -> tuple[list[str], int]:
    """Normalise, drop empties, de-duplicate, sort by code point.

    Returns (ordered_words, collapsed) where *collapsed* is how many input
    entries disappeared (exact duplicates plus Unicode-form duplicates).
    """
    unique = {n for n in (normalize_word(w) for w in words) if n}
    return sorted(unique), len(words) - len(unique)


def in_range(word: str, start: str, end: str | None) -> bool:
    """True if ``start <= word < end`` (``start == ""`` and ``end is None`` are unbounded)."""
    return word >= start and (end is None or word < end)


def common_prefix(a: str, b: str) -> str:
    return os.path.commonprefix([a, b])


def build_ranges(ordered: list[str], set_size: int) -> list[dict]:
    """Cut *ordered* (output of prepare_words) into contiguous half-open ranges."""
    if set_size < 1:
        raise ValueError("set_size must be >= 1")
    chunks = [ordered[i : i + set_size] for i in range(0, len(ordered), set_size)]
    sets: list[dict] = []
    for i, chunk in enumerate(chunks):
        sets.append(
            {
                "index": i,
                # Label for humans/prompts only; the range itself is start/end below.
                "prefix": common_prefix(chunk[0], chunk[-1]) or chunk[0][:1],
                # Inclusive. "" for the first range = below every word.
                "range_start": "" if i == 0 else chunk[0],
                # Exclusive: the start of the next range. None for the last range.
                "range_end": chunks[i + 1][0] if i + 1 < len(chunks) else None,
                "word_count": len(chunk),
                "words": chunk,
            }
        )
    return sets


def boundaries_of(sets: list[dict]) -> list[str]:
    """Sorted list of range starts, for bisect."""
    return [s["range_start"] for s in sets]


def locate_range(boundaries: list[str], word: str) -> int:
    """Index of the range that contains *word* (word must already be normalised)."""
    return bisect.bisect_right(boundaries, word) - 1


def verify_partition(sets: list[dict], ordered: list[str]) -> None:
    """Raise AssertionError unless *sets* exactly partition *ordered*.

    Checks: first range unbounded below, last unbounded above, each range's end
    equals the next range's start (strictly increasing), every word lands in
    exactly one range, and recorded word counts match.
    """
    problems: list[str] = []
    if not sets:
        raise AssertionError("no ranges")
    if sets[0]["range_start"] != "":
        problems.append("first range does not start at ''")
    if sets[-1]["range_end"] is not None:
        problems.append("last range has an upper end")
    for a, b in zip(sets, sets[1:]):
        if a["range_end"] != b["range_start"]:
            problems.append(f"gap/overlap between ranges {a['index']} and {b['index']}")
        if not a["range_start"] < b["range_start"]:
            problems.append(f"range starts not strictly increasing at {b['index']}")

    boundaries = boundaries_of(sets)
    counts = [0] * len(sets)
    for w in ordered:
        i = locate_range(boundaries, w)
        if not in_range(w, sets[i]["range_start"], sets[i]["range_end"]):
            problems.append(f"word {w!r} not inside its located range {i}")
        counts[i] += 1
    for s, c in zip(sets, counts):
        if c != s["word_count"] or c != len(s["words"]):
            problems.append(
                f"range {s['index']}: counted {c}, recorded {s['word_count']}"
            )
    if sum(counts) != len(ordered):
        problems.append(f"{sum(counts)} words placed, expected {len(ordered)}")
    if problems:
        raise AssertionError(
            "Range partition invalid:\n  " + "\n  ".join(problems[:20])
        )


def sets_fingerprint(sets: list[dict]) -> str:
    """Stable hash of the range boundaries; changes whenever the ranges change."""
    payload = json.dumps(
        [[s["range_start"], s["range_end"], s["word_count"]] for s in sets],
        ensure_ascii=False,
    )
    return hashlib.sha256(payload.encode("utf-8")).hexdigest()[:16]
