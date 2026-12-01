"""cleanup/non_bengali_fix.py — propose in-place repairs for non-Bengali characters (#144).

Never deletes anything. Dry run by default: it writes a proposal file and changes no data.
Repairs (pure functions below):
  * devanagari   Devanagari letters -> the Bengali letter of the same name (নौ -> নৌ), then a
                 repeated vowel sign (ঠিকাানা -> ঠিকানা) is collapsed. Used only if the result is
                 pure Bengali.
  * digits       ASCII digits -> Bengali digits in text, except inside Latin tokens (H2O, CO2).
  * markup       <eng>cymbal</eng> -> cymbal
Not repaired (left for a human): other scripts (Arabic, Cyrillic, CJK...), anything in spellings.

Tiers for a synonym/antonym (a reference to another word): A = the repaired text is an existing
word; B = pure Bengali but not a known word; C = cannot be repaired. Free text (meaning,
example) has tier "text".

Run from scripts/python_enrichment/:
    poetry run python src/cleanup/non_bengali_fix.py                 # proposal only
"""

import argparse
import json
import re
import sys
import unicodedata
from collections import Counter
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent.parent))

from cleanup.non_bengali_check import classify  # noqa: E402

_BENGALI_DIGITS = str.maketrans("0123456789", "০১২৩৪৫৬৭৮৯")
_REPEATED_SIGN = re.compile("([া-ৌ])\\1+")
_DIGITS_OUTSIDE_LATIN = re.compile(r"(?<![A-Za-z0-9])[0-9]+(?![A-Za-z])")
_ENG_TAG = re.compile(r"</?eng>")


def nfc(text: str) -> str:
    return unicodedata.normalize("NFC", text)


def devanagari_to_bengali(text: str) -> str | None:
    """Replace Devanagari characters by the Bengali ones of the same name; None if one has no twin."""
    out = []
    for ch in text:
        name = unicodedata.name(ch, "")
        if name.startswith("DEVANAGARI ") and ch not in "।॥":
            try:
                out.append(unicodedata.lookup("BENGALI " + name[len("DEVANAGARI ") :]))
            except KeyError:
                return None
        else:
            out.append(ch)
    return _REPEATED_SIGN.sub(r"\1", "".join(out))


def _foreign_left(text: str) -> bool:
    return any(
        (c := classify(ch, "text")) and c.startswith("foreign_script") for ch in text
    )


def fix_text(text: str, field: str) -> tuple[str, list[str]]:
    """Return (repaired text, rules applied). Spellings are never repaired."""
    if field == "spelling":
        return text, []
    rules, new = [], text
    if _ENG_TAG.search(new):
        new, rules = _ENG_TAG.sub("", new), rules + ["markup"]
    if any("DEVANAGARI" in unicodedata.name(ch, "") for ch in new):
        converted = devanagari_to_bengali(new)
        if converted is not None and not _foreign_left(converted):
            new, rules = converted, rules + ["devanagari"]
    fixed_digits = _DIGITS_OUTSIDE_LATIN.sub(
        lambda m: m.group().translate(_BENGALI_DIGITS), new
    )
    if fixed_digits != new:
        new, rules = fixed_digits, rules + ["digits"]
    return nfc(new), rules


def tier_of(field: str, original: str, repaired: str, known: set[str]) -> str:
    if field not in ("synonym", "antonym"):
        return "text"
    if _foreign_left(repaired):
        return "C"
    return "A" if nfc(repaired).strip() in known else "B"


def plan_doc(doc: dict, known: set[str]) -> list[dict]:
    """Proposed changes for one word: {word, meaning_id, field, before, after, rules, tier}."""
    out = []
    for mid, m in (doc.get("meanings") or {}).items():
        items = [
            ("meaning", m.get("text") or "", None),
            ("example", m.get("exampleSentence") or "", None),
        ]
        items += [
            ("synonym", x, i)
            for i, x in enumerate(m.get("synonyms") or [])
            if isinstance(x, str)
        ]
        items += [
            ("antonym", x, i)
            for i, x in enumerate(m.get("antonyms") or [])
            if isinstance(x, str)
        ]
        for field, before, index in items:
            after, rules = fix_text(before, field)
            if rules and after != before:
                out.append({"word": doc["spelling"], "word_id": doc.get("id"), "doc_id": str(doc["_id"]), "meaning_id": mid,
                            "field": field, "index": index, "before": before, "after": after, "rules": rules,
                            "tier": tier_of(field, before, after, known)})  # fmt: skip
    return out


def doc_updates(doc: dict) -> tuple[dict, int]:
    """MongoDB $set paths that apply every repair to one word, and the number of changes
    skipped because they would make two meanings of the word identical. Idempotent."""
    updates: dict = {}
    skipped = 0
    meanings = doc.get("meanings") or {}
    texts = Counter(m.get("text") for m in meanings.values())
    for mid, m in meanings.items():
        text, rules = fix_text(m.get("text") or "", "meaning")
        if rules and text != m.get("text"):
            if texts[text] and text != m.get(
                "text"
            ):  # another meaning already has this text
                skipped += 1
            else:
                updates[f"meanings.{mid}.text"] = text
                texts[text] += 1
        example, rules = fix_text(m.get("exampleSentence") or "", "example")
        if rules and example != m.get("exampleSentence"):
            updates[f"meanings.{mid}.exampleSentence"] = example
        for key, field in (("synonyms", "synonym"), ("antonyms", "antonym")):
            items = m.get(key) or []
            fixed = list(
                dict.fromkeys(
                    fix_text(x, field)[0] if isinstance(x, str) else x for x in items
                )
            )
            if fixed != items:
                updates[f"meanings.{mid}.{key}"] = fixed
    return updates, skipped


def main():
    parser = argparse.ArgumentParser(
        description="Propose repairs for non-Bengali characters (no deletions)"
    )
    parser.add_argument("--mongo", default="mongodb://localhost:27017")
    parser.add_argument("--db", default="Dictionary")
    parser.add_argument("--out", default="data/discovery/non_bengali_fix_proposal.json")
    parser.add_argument(
        "--apply",
        action="store_true",
        help="Write all repairs to the database (default: proposal only)",
    )
    args = parser.parse_args()

    from pymongo import MongoClient

    words = MongoClient(args.mongo)[args.db]["Words"]
    docs = list(words.find({"status": "ACTIVE"}))
    known = {nfc(d["spelling"]).strip() for d in docs}
    proposals = [p for d in docs for p in plan_doc(d, known)]
    counts = Counter((r, p["field"], p["tier"]) for p in proposals for r in p["rules"])
    print(
        f"words scanned: {len(docs):,} | proposed changes: {len(proposals):,} in {len({p['doc_id'] for p in proposals}):,} words\n"
    )
    for (rule, field, tier), n in sorted(counts.items()):
        print(f"  {rule:11s} {field:9s} tier {tier:5s} {n:6,}")
    Path(args.out).parent.mkdir(parents=True, exist_ok=True)
    Path(args.out).write_text(
        json.dumps(proposals, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    print(f"\nproposal -> {args.out}")
    if not args.apply:
        print("(dry run: nothing was changed; use --apply to write)")
        return
    from pymongo import UpdateOne

    ops, skipped = [], 0
    for d in docs:
        updates, skip = doc_updates(d)
        skipped += skip
        if updates:
            ops.append(UpdateOne({"_id": d["_id"]}, {"$set": updates}))
    result = words.bulk_write(ops, ordered=False) if ops else None
    print(
        f"applied: {result.modified_count if result else 0:,} words modified | changes skipped to avoid duplicate meanings: {skipped}"
    )


if __name__ == "__main__":
    main()
