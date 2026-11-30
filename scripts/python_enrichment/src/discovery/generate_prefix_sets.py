"""discovery/generate_prefix_sets.py

Cuts the sorted dictionary into contiguous, gap-free ranges (see discovery/ranges.py)
and writes them to data/discovery/prefix_sets.json. Reads words only; writes no database.

Run from scripts/python_enrichment/:
    poetry run python src/discovery/generate_prefix_sets.py                 # local Mongo
    poetry run python src/discovery/generate_prefix_sets.py --set-size 8 --preview 2
    poetry run python src/discovery/generate_prefix_sets.py --source file --words-file words.json

Output: {"meta": {"total_sets", "total_words", "set_size"},
         "sets": [{"index", "range_start", "range_end", "words"}, ...]}
"""

import argparse
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent.parent))

from discovery.ranges import build_ranges, prepare_words  # noqa: E402
from logger import logger  # noqa: E402

sys.stdout.reconfigure(encoding="utf-8")


def load_words_from_file(path: str) -> list[str]:
    with open(path, encoding="utf-8") as f:
        data = json.load(f)
    if isinstance(data, dict) and "missing_words" in data:
        return [w for w, _ in data["missing_words"]]
    if data and isinstance(data[0], list):
        return [w for w, *_ in data]
    return data


def load_words_from_db(mongo_uri: str, db_name: str) -> list[str]:
    from pymongo import MongoClient

    with MongoClient(mongo_uri) as client:
        docs = client[db_name]["Words"].find(
            {"status": "ACTIVE"}, {"spelling": 1, "_id": 0}
        )
        return [d["spelling"] for d in docs if d.get("spelling")]


def main():
    parser = argparse.ArgumentParser(description="Generate gap-free word ranges")
    parser.add_argument("--source", choices=["file", "db"], default="db")
    parser.add_argument("--words-file")
    parser.add_argument("--mongo", default="mongodb://localhost:27017")
    parser.add_argument("--db", default="Dictionary")
    parser.add_argument("--set-size", type=int, default=150)
    parser.add_argument("--out", default="data/discovery/prefix_sets.json")
    parser.add_argument(
        "--preview", type=int, default=0, help="Print first N ranges and exit"
    )
    args = parser.parse_args()

    if args.source == "file":
        words = load_words_from_file(args.words_file)
    else:
        words = load_words_from_db(args.mongo, args.db)
    ordered = prepare_words(words)
    sets = build_ranges(ordered, args.set_size)
    logger.info(
        f"{len(words)} entries -> {len(ordered)} unique words -> {len(sets)} ranges"
    )

    if args.preview:
        for s in sets[: args.preview]:
            print(
                f"#{s['index']} [{s['range_start']!r}, {s['range_end']!r}) {s['words']}"
            )
        return

    Path(args.out).parent.mkdir(parents=True, exist_ok=True)
    meta = {
        "total_sets": len(sets),
        "total_words": len(ordered),
        "set_size": args.set_size,
    }
    with open(args.out, "w", encoding="utf-8") as f:
        json.dump({"meta": meta, "sets": sets}, f, ensure_ascii=False, indent=2)
    logger.info(f"Saved to {args.out}")


if __name__ == "__main__":
    main()
