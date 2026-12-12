"""Load phrases.json into a LOCAL backend through POST /api/v1/phrases. Resumable.

    SHOBDO_SESSION_SECRET=<the secret the local backend runs with> \
    poetry run python src/phrases/load.py --input data/phrases/phrases.json \
        --progress data/phrases/load_progress.json [--base-url http://localhost:9000] [--threads 2]

The progress file maps text → phrase id (or "exists"); a rerun skips those. Snapshot the database first
(src/store/snapshot.py), and run data/mongodump/create-indexes.js so the Phrases schema is in place.
"""

import argparse
import json
import os
import sys
import threading
from concurrent.futures import ThreadPoolExecutor, as_completed
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent.parent))

from phrases.client import PhraseClient, PhraseExists  # noqa: E402


def load(payloads: list[dict], client, progress: dict, save, threads: int = 2) -> dict:
    """Creates every payload whose text is not in progress yet. Returns counts by outcome."""
    todo = [p for p in payloads if p["text"] not in progress]
    counts = {
        "created": 0,
        "exists": 0,
        "failed": 0,
        "skipped": len(payloads) - len(todo),
    }
    lock = threading.Lock()

    def one(payload):
        try:
            return payload["text"], client.create(payload)["id"]
        except PhraseExists:
            return payload["text"], "exists"
        except Exception as ex:  # noqa: BLE001 — reported and left for a rerun
            return payload["text"], ex

    with ThreadPoolExecutor(max_workers=threads) as pool:
        for i, future in enumerate(as_completed(pool.submit(one, p) for p in todo), 1):
            text, outcome = future.result()
            with lock:
                if isinstance(outcome, Exception):
                    counts["failed"] += 1
                    print(f"  failed: {text}: {outcome}")
                else:
                    progress[text] = outcome
                    counts["exists" if outcome == "exists" else "created"] += 1
                if i % 200 == 0 or i == len(todo):
                    save(progress)
                    print(f"  {i}/{len(todo)}", flush=True)
    return counts


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--input", type=Path, required=True)
    ap.add_argument("--progress", type=Path, required=True)
    ap.add_argument("--base-url", default="http://localhost:9000")
    ap.add_argument("--threads", type=int, default=2)
    args = ap.parse_args()

    client = PhraseClient(args.base_url, os.environ.get("SHOBDO_SESSION_SECRET", ""))
    payloads = json.loads(args.input.read_text(encoding="utf-8"))
    progress = (
        json.loads(args.progress.read_text(encoding="utf-8"))
        if args.progress.exists()
        else {}
    )

    def save(p):
        args.progress.write_text(json.dumps(p, ensure_ascii=False), encoding="utf-8")

    counts = load(payloads, client, progress, save, args.threads)
    print(
        counts,
        "| stored now:",
        client.count("IDIOM"),
        "idioms,",
        client.count("PROVERB"),
        "proverbs",
    )


if __name__ == "__main__":
    main()
