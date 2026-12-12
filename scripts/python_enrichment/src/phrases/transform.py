"""Turn the curated idiom list into Phrases API payloads (no AI, plain rules).

Input: data/discovery/idioms/idioms.jsonl (see its README). Kept: entries found in at least
MIN_SOURCES collections, with a meaning, and no flag (single word, no meaning, foreign proverb, long).

    poetry run python src/phrases/transform.py \
        --input data/discovery/idioms/idioms.jsonl --out-dir data/phrases
    → phrases.json (payloads for POST /api/v1/phrases) and left_out.json ({text: reason})
"""

import argparse
import json
import re
import unicodedata
from collections import Counter
from pathlib import Path

MIN_SOURCES = 2
MAX_MEANINGS = 6
MAX_EXAMPLES = 3
MAX_VARIANTS = 6
KIND = {"idiom": "IDIOM", "proverb": "PROVERB"}
BENGALI = re.compile(r"[ঀ-৿]")


def nfc(text: str) -> str:
    return unicodedata.normalize("NFC", (text or "").strip())


def reason_to_leave_out(entry: dict) -> str | None:
    """Why an entry is not loaded, or None to load it."""
    if entry.get("flags"):
        return "flagged: " + ",".join(entry["flags"])
    if not any(nfc(m.get("text")) for m in entry.get("meanings", [])):
        return "no meaning"
    if len(entry.get("sources", [])) < MIN_SOURCES:
        return f"fewer than {MIN_SOURCES} sources"
    if not BENGALI.search(entry.get("text", "")):
        return "not Bengali"
    if entry.get("kind") not in KIND:
        return "unknown kind"
    return None


def _unique(items, limit: int) -> list[str]:
    seen, out = set(), []
    for item in items:
        text = nfc(item)
        if text and text not in seen:
            seen.add(text)
            out.append(text)
    return out[:limit]


def to_payload(entry: dict) -> dict:
    """One curated entry → the body of POST /api/v1/phrases."""
    text = nfc(entry["text"])
    meanings, seen = [], set()
    for m in entry["meanings"]:
        t = nfc(m.get("text"))
        if t and t not in seen:
            seen.add(t)
            meanings.append({"text": t, "source": m.get("source", "")})
    return {
        "text": text,
        "kind": KIND[entry["kind"]],
        "meanings": meanings[:MAX_MEANINGS],
        "literalMeaning": nfc(entry.get("literal_meaning")),
        "examples": _unique(
            (x.get("text") for x in entry.get("examples", [])), MAX_EXAMPLES
        ),
        "variants": [
            v for v in _unique(entry.get("variants", []), MAX_VARIANTS + 1) if v != text
        ][:MAX_VARIANTS],
        "sources": [
            {
                "name": s.get("source", ""),
                "url": s.get("url", ""),
                "license": s.get("license", ""),
            }
            for s in entry.get("sources", [])
        ],
    }


def transform(rows: list[dict]) -> tuple[list[dict], dict[str, str]]:
    payloads, left_out = [], {}
    for entry in rows:
        reason = reason_to_leave_out(entry)
        if reason:
            left_out[entry.get("text", "")] = reason
        else:
            payloads.append(to_payload(entry))
    return payloads, left_out


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--input", type=Path, required=True)
    ap.add_argument("--out-dir", type=Path, required=True)
    args = ap.parse_args()

    rows = [
        json.loads(line) for line in args.input.open(encoding="utf-8") if line.strip()
    ]
    payloads, left_out = transform(rows)
    args.out_dir.mkdir(parents=True, exist_ok=True)
    (args.out_dir / "phrases.json").write_text(
        json.dumps(payloads, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    (args.out_dir / "left_out.json").write_text(
        json.dumps(left_out, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    kinds = Counter(p["kind"] for p in payloads)
    print(
        f"{len(payloads)} phrases ({kinds['IDIOM']} idioms, {kinds['PROVERB']} proverbs), {len(left_out)} left out"
    )


if __name__ == "__main__":
    main()
