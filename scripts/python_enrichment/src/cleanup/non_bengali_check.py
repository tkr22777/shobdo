"""cleanup/non_bengali_check.py — find non-Bengali characters in every ACTIVE word (#144).

Scans spelling, meaning text, example sentence, pronunciation, synonyms and antonyms and
reports what it finds. Read-only: it never changes data. Use it as a gate before a seed update.

Categories (a character that is allowed gets no category):
  foreign_script:<NAME>  a letter of another script (DEVANAGARI, CYRILLIC, ARABIC, HANGUL, ...)
  latin                  an ASCII letter
  ascii_digit            an ASCII digit (Bengali digits ০-৯ are fine in text, not in a spelling)
  bengali_digit          a Bengali digit inside a spelling
  punctuation            punctuation that is not allowed in that field (spellings allow only - and space)
  symbol_or_control      anything else: symbols, control characters, odd spaces
  zero_width             ZWJ/ZWNJ — legitimate in a few Bengali words, listed for review, not a problem

Run from scripts/python_enrichment/:
    poetry run python src/cleanup/non_bengali_check.py
Output: a summary on screen and the full findings in data/discovery/non_bengali_report.json
"""

import argparse
import json
import sys
import unicodedata
from collections import Counter, defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent.parent))

# Allowed in running text (meanings, examples, pronunciation) but not in a spelling.
# "।" (U+0964) is Bengali's full stop; it lives in the Devanagari block.
_TEXT_PUNCTUATION = set(",;:.?!'\"()[]/%&…—–‘’“”।॥")
_INFO = {"zero_width"}


def classify(ch: str, field: str) -> str | None:
    """Category of one character in *field* ("spelling" or any text field), None if allowed."""
    cp = ord(ch)
    if ch in (" ", "-"):
        return None
    if ch in ("\u200c", "\u200d"):
        return "zero_width"
    if 0x0980 <= cp <= 0x09FF:
        return (
            "bengali_digit" if 0x09E6 <= cp <= 0x09EF and field == "spelling" else None
        )
    if ch in _TEXT_PUNCTUATION:
        return None if field != "spelling" else "punctuation"
    if "a" <= ch <= "z" or "A" <= ch <= "Z":
        return "latin"
    if ch in "0123456789":
        return "ascii_digit"
    category = unicodedata.category(ch)
    if category[0] in "LMN":  # letters, marks and digits of another script
        return "foreign_script:" + unicodedata.name(ch, "UNKNOWN").split()[0]
    if category[0] == "P":
        return "punctuation"
    return "symbol_or_control"


def scan_text(text: str, field: str) -> dict[str, list[str]]:
    """{category: [characters]} for the offending characters of *text*."""
    found: dict[str, list[str]] = {}
    for ch in text:
        category = classify(ch, field)
        if category:
            found.setdefault(category, []).append(ch)
    return found


def scan_doc(doc: dict) -> list[dict]:
    """Findings for one word document: one per offending (field, text)."""
    parts = [("spelling", doc["spelling"], None)]
    for mid, m in (doc.get("meanings") or {}).items():
        parts.append(("meaning", m.get("text") or "", mid))
        parts.append(("example", m.get("exampleSentence") or "", mid))
        parts.append(("pronunciation", m.get("pronunciation") or "", mid))
        parts += [
            ("synonym", x, mid) for x in m.get("synonyms") or [] if isinstance(x, str)
        ]
        parts += [
            ("antonym", x, mid) for x in m.get("antonyms") or [] if isinstance(x, str)
        ]
    findings = []
    for field, text, mid in parts:
        for category, chars in scan_text(
            text, "spelling" if field == "spelling" else "text"
        ).items():
            findings.append(
                {
                    "word": doc["spelling"],
                    "word_id": doc.get("id"),
                    "meaning_id": mid,
                    "field": field,
                    "category": category,
                    "chars": sorted({f"U+{ord(c):04X} {c}" for c in chars}),
                    "text": text if len(text) <= 120 else text[:120] + "…",
                }
            )
    return findings


def summarize(findings: list[dict]) -> dict:
    """Counts per category and field, and the number of distinct words affected."""
    cell: dict[tuple[str, str], int] = Counter(
        (f["category"].split(":")[0], f["field"]) for f in findings
    )
    words = defaultdict(set)
    for f in findings:
        if f["category"] not in _INFO:
            words[f["category"]].add(f["word_id"] or f["word"])
    return {
        "by_category_and_field": {
            f"{c} / {fl}": n for (c, fl), n in sorted(cell.items())
        },
        "distinct_words_per_category": {c: len(w) for c, w in sorted(words.items())},
        "distinct_words_with_a_problem": (
            len(set().union(*words.values())) if words else 0
        ),
    }


def main():
    parser = argparse.ArgumentParser(
        description="Find non-Bengali characters in all ACTIVE words"
    )
    parser.add_argument("--mongo", default="mongodb://localhost:27017")
    parser.add_argument("--db", default="Dictionary")
    parser.add_argument("--out", default="data/discovery/non_bengali_report.json")
    args = parser.parse_args()

    from pymongo import MongoClient

    words = MongoClient(args.mongo)[args.db]["Words"]
    findings, total = [], 0
    for doc in words.find({"status": "ACTIVE"}):
        total += 1
        findings += scan_doc(doc)

    summary = summarize(findings)
    print(
        f"scanned {total:,} ACTIVE words | findings: {len(findings):,} | words with a problem: {summary['distinct_words_with_a_problem']:,}\n"
    )
    for key, n in summary["by_category_and_field"].items():
        print(f"  {key:42s} {n:7,}")
    print("\ndistinct words per category:", summary["distinct_words_per_category"])
    Path(args.out).parent.mkdir(parents=True, exist_ok=True)
    Path(args.out).write_text(
        json.dumps(
            {"summary": summary, "findings": findings}, ensure_ascii=False, indent=1
        ),
        encoding="utf-8",
    )
    print(f"\nfull report -> {args.out}")


if __name__ == "__main__":
    main()
