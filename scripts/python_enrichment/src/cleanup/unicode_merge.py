"""cleanup/unicode_merge.py — fix words stored in several Unicode forms (#140).

ড় ঢ় য় exist precomposed (U+09DC/09DD/09DF) and as base letter + nukta (U+09BC). The same word
was stored under both forms, usually with different meanings. This plans (pure logic) and
applies (CLI, local MongoDB) the fix:

  * every spelling and every meaning text is stored as NFC;
  * words whose spelling is equal after NFC are merged: the entry with the most meanings is
    kept, it gets the union of all meanings (same text = same meaning, synonyms/antonyms are
    unioned) and the other entries are soft-deleted (status DELETED, reversible).

Run from scripts/python_enrichment/ (dry run unless --apply):
    poetry run python src/cleanup/unicode_merge.py
    poetry run python src/cleanup/unicode_merge.py --apply
"""

import argparse
import sys
import unicodedata
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent.parent))


def nfc(text: str) -> str:
    return unicodedata.normalize("NFC", text)


def _merge_lists(*lists: list[str]) -> list[str]:
    return list(dict.fromkeys(nfc(x) for items in lists for x in items or []))


def _normalised_meanings(docs: list[dict]) -> dict[str, dict]:
    """Meanings of *docs* (survivor first) keyed by id, texts in NFC, one per distinct text."""
    by_text: dict[str, tuple[str, dict]] = {}
    for doc in docs:
        for mid, m in (doc.get("meanings") or {}).items():
            text = nfc(m["text"])
            if (
                text in by_text
            ):  # same meaning: keep the first, union the synonyms/antonyms
                kept = by_text[text][1]
                kept["synonyms"] = _merge_lists(kept.get("synonyms"), m.get("synonyms"))
                kept["antonyms"] = _merge_lists(kept.get("antonyms"), m.get("antonyms"))
                continue
            by_text[text] = (
                mid,
                {
                    **m,
                    "text": text,
                    "exampleSentence": (
                        nfc(m["exampleSentence"])
                        if m.get("exampleSentence")
                        else m.get("exampleSentence")
                    ),
                    "synonyms": _merge_lists(m.get("synonyms")),
                    "antonyms": _merge_lists(m.get("antonyms")),
                },
            )
    return {mid: m for mid, m in by_text.values()}


def plan(docs: list[dict]) -> list[dict]:
    """Operations to fix *docs* (ACTIVE word documents).

    Each operation is {"_id", "set": {...}} or {"_id", "set": {"status": "DELETED"}}. Applying the
    plan twice changes nothing the second time.
    """
    groups: dict[str, list[dict]] = {}
    for d in docs:
        groups.setdefault(nfc(d["spelling"]).strip(), []).append(d)

    ops = []
    for spelling, group in groups.items():
        group.sort(key=lambda d: (-len(d.get("meanings") or {}), str(d["_id"])))
        survivor = group[0]
        meanings = _normalised_meanings(group)
        changes = {}
        if survivor["spelling"] != spelling:
            changes["spelling"] = spelling
        if meanings != (survivor.get("meanings") or {}):
            changes["meanings"] = meanings
        if changes:
            ops.append({"_id": survivor["_id"], "set": changes})
        ops += [{"_id": d["_id"], "set": {"status": "DELETED"}} for d in group[1:]]
    return ops


def apply_in_memory(docs: list[dict], ops: list[dict]) -> list[dict]:
    """What the database would look like after *ops* (used by the tests)."""
    by_id = {d["_id"]: {**d} for d in docs}
    for op in ops:
        by_id[op["_id"]].update(op["set"])
    return list(by_id.values())


def report(docs: list[dict], ops: list[dict]) -> dict:
    by_id = {d["_id"]: d for d in docs}
    deleted = [o for o in ops if o["set"].get("status") == "DELETED"]
    updated = [o for o in ops if o["set"].get("status") != "DELETED"]
    gained = sum(
        max(0, len(o["set"]["meanings"]) - len(by_id[o["_id"]].get("meanings") or {}))
        for o in updated
        if "meanings" in o["set"]
    )
    return {
        "active words": len(docs),
        "merged away (soft-deleted)": len(deleted),
        "updated (NFC and/or merged meanings)": len(updated),
        "  of which spelling changed to NFC": sum(
            "spelling" in o["set"] for o in updated
        ),
        "  meanings gained by merging": gained,
        "active words after": len(docs) - len(deleted),
    }


def main():
    parser = argparse.ArgumentParser(
        description="Merge words stored in several Unicode forms"
    )
    parser.add_argument("--mongo", default="mongodb://localhost:27017")
    parser.add_argument("--db", default="Dictionary")
    parser.add_argument(
        "--apply", action="store_true", help="Write the changes (default: dry run)"
    )
    args = parser.parse_args()

    from pymongo import MongoClient, UpdateOne

    words = MongoClient(args.mongo)[args.db]["Words"]
    docs = list(words.find({"status": "ACTIVE"}))
    ops = plan(docs)
    for k, v in report(docs, ops).items():
        print(f"{k:42s} {v:,}")
    if not args.apply:
        print("\nDry run: nothing written. Use --apply to write.")
        return
    result = words.bulk_write(
        [UpdateOne({"_id": o["_id"]}, {"$set": o["set"]}) for o in ops], ordered=False
    )
    print(f"\nApplied: {result.modified_count:,} documents modified.")


if __name__ == "__main__":
    main()
