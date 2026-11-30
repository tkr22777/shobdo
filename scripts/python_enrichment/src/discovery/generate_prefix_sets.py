"""discovery/generate_prefix_sets.py

Builds contiguous, gap-free ranges over the sorted dictionary so an LLM can be
asked, range by range, which words are missing.

Ordering: every word is NFC-normalised and sorted by Unicode code point (see
discovery/ranges.py). Ranges are half-open: range i is [start_i, start_{i+1}).
The first range starts at "" and the last has no upper end, so every possible
word falls in exactly one range. Nothing is filtered out (suffix entries such as
"-মান" and multi-word phrases are kept), and the partition is verified before
anything is written.

Data policy: reads the LOCAL dataset only. The default is the local MongoDB
(mongodb://localhost:27017); a non-local URI is refused unless --allow-remote.
Nothing here writes to any database.

Run from scripts/python_enrichment/:
    # From the local dictionary (default)
    poetry run python src/discovery/generate_prefix_sets.py

    # From a word-list file instead
    poetry run python src/discovery/generate_prefix_sets.py --source file \
        --words-file data/some_words.json

    # Preview the first 2 ranges (with a tiny set size) without saving
    poetry run python src/discovery/generate_prefix_sets.py --set-size 8 --preview 2

Output: data/discovery/prefix_sets.json
    {
      "meta": { "total_sets": 706, "total_words": 105772, "set_size": 150,
                "encoding": "NFC", "order": "unicode-code-point",
                "ranges_complete": true, ... },
      "sets": [
        {
          "index": 0,
          "prefix": "অ",            <- label only (common prefix of the words)
          "range_start": "",        <- inclusive; "" = below every word
          "range_end": "অকচ",       <- exclusive; null = no upper end
          "word_count": 150,
          "words": ["-আত্মা", ..., "অকচ-..."]
        },
        ...
      ]
    }
"""

import argparse
import json
import sys
from pathlib import Path
from urllib.parse import urlparse

# Allow imports of config / logger / discovery from the parent src/ directory
sys.path.insert(0, str(Path(__file__).parent.parent))

from discovery.ranges import (  # noqa: E402
    build_ranges,
    prepare_words,
    sets_fingerprint,
    verify_partition,
)
from logger import logger  # noqa: E402

sys.stdout.reconfigure(encoding="utf-8")

_LOCAL_HOSTS = {"localhost", "127.0.0.1", "::1", "0.0.0.0"}


def is_local_uri(uri: str) -> bool:
    """True if every host in a MongoDB URI is a loopback address."""
    if uri.startswith("mongodb+srv://"):
        return False  # SRV records always point at a remote cluster
    netloc = urlparse(uri).netloc.rsplit("@", 1)[-1]
    hosts = []
    for part in netloc.split(","):
        if part.startswith("["):  # IPv6 literal, e.g. [::1]:27017
            hosts.append(part[1 : part.index("]")] if "]" in part else part)
        else:
            hosts.append(part.rsplit(":", 1)[0] if ":" in part else part)
    return bool(hosts) and all(h in _LOCAL_HOSTS for h in hosts)


def load_words_from_file(path: str) -> list[str]:
    with open(path, encoding="utf-8") as f:
        data = json.load(f)
    if isinstance(data, dict) and "missing_words" in data:
        return [w for w, _ in data["missing_words"]]
    if isinstance(data, list):
        if data and isinstance(data[0], list):
            return [w for w, *_ in data]
        return data
    raise ValueError(f"Unrecognised format in {path}")


def load_words_from_db(mongo_uri: str, db_name: str) -> list[str]:
    from pymongo import MongoClient

    client = MongoClient(mongo_uri)
    col = client[db_name]["Words"]
    words = []
    for doc in col.find({"status": "ACTIVE"}, {"spelling": 1, "_id": 0}):
        s = doc.get("spelling", "").strip()
        if s:
            words.append(s)
    logger.info(f"Loaded {len(words)} words from MongoDB.")
    return words


def preview_sets(sets: list[dict], n: int):
    for s in sets[:n]:
        start = repr(s["range_start"]) if s["range_start"] else "'' (beginning)"
        end = repr(s["range_end"]) if s["range_end"] is not None else "None (end)"
        print(f"\n{'─' * 60}")
        print(f"Set #{s['index']}  label='{s['prefix']}'  words={s['word_count']}")
        print(f"  Range: [{start} , {end})")
        print(f"  Words: {s['words']}")


def main():
    parser = argparse.ArgumentParser(
        description="Generate contiguous Bangla word ranges for LLM gap discovery"
    )
    parser.add_argument("--source", choices=["file", "db"], default="db")
    parser.add_argument("--words-file", default=None, help="Required for --source file")
    parser.add_argument("--mongo", default="mongodb://localhost:27017")
    parser.add_argument("--db", default="Dictionary")
    parser.add_argument(
        "--allow-remote",
        action="store_true",
        help="Permit reading from a non-local MongoDB (default: local only)",
    )
    parser.add_argument("--set-size", type=int, default=150)
    parser.add_argument("--out", default="data/discovery/prefix_sets.json")
    parser.add_argument(
        "--preview",
        type=int,
        default=0,
        help="Print first N sets to stdout and exit without saving",
    )
    parser.add_argument(
        "--dry-run",
        action="store_true",
        help="Check imports only; skip loading words and file writes",
    )
    args = parser.parse_args()

    if args.dry_run:
        logger.info(
            f"[DRY RUN] Imports OK. Would load words from {args.source} and write ranges to {args.out}. No reads or writes."
        )
        return

    if args.source == "db":
        if not is_local_uri(args.mongo) and not args.allow_remote:
            logger.error(
                "Refusing to read from a non-local MongoDB. Use the local dataset, "
                "or pass --allow-remote if you really mean it."
            )
            sys.exit(1)
        words = load_words_from_db(args.mongo, args.db)
    else:
        if not args.words_file:
            logger.error("--words-file is required with --source file")
            sys.exit(1)
        words = load_words_from_file(args.words_file)
    logger.info(f"Loaded {len(words)} words from {args.source}.")

    ordered, collapsed = prepare_words(words)
    if collapsed:
        logger.info(
            f"{collapsed} entries collapsed by NFC normalisation / de-duplication "
            f"({len(words)} -> {len(ordered)})."
        )

    sets = build_ranges(ordered, args.set_size)
    verify_partition(sets, ordered)  # raises if there is any gap, overlap or lost word
    logger.info(
        f"Generated {len(sets)} contiguous ranges (set_size={args.set_size}); "
        "partition verified: no gaps, no overlaps, no lost words."
    )

    if args.preview > 0:
        preview_sets(sets, args.preview)
        return

    Path(args.out).parent.mkdir(parents=True, exist_ok=True)
    output = {
        "meta": {
            "total_sets": len(sets),
            "total_words": len(ordered),
            "input_entries": len(words),
            "collapsed_entries": collapsed,
            "set_size": args.set_size,
            "encoding": "NFC",
            "order": "unicode-code-point",
            "ranges_complete": True,
            "fingerprint": sets_fingerprint(sets),
            "source": args.source,
            "words_file": args.words_file if args.source == "file" else None,
        },
        "sets": sets,
    }
    with open(args.out, "w", encoding="utf-8") as f:
        json.dump(output, f, ensure_ascii=False, indent=2)
    logger.info(f"Saved to {args.out}.")


if __name__ == "__main__":
    main()
