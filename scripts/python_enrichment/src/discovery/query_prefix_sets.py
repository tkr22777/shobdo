"""discovery/query_prefix_sets.py

Asks Gemini, range by range, which Bangla words and phrases are missing, as full
entries (one per meaning: word, meaning, part_of_speech, example_sentence, synonyms,
antonyms). Each range's answer (a JSON array, cleaned: NFC, not already in the
dictionary, de-duplicated) is saved to its own file; --combine merges them later.
Reads data/discovery/prefix_sets.json; writes only local JSON; never touches a database.

Run from scripts/python_enrichment/:
    poetry run python src/discovery/query_prefix_sets.py --preview-prompt 0   # no API call
    poetry run python src/discovery/query_prefix_sets.py --limit 3            # try 3 ranges
    poetry run python src/discovery/query_prefix_sets.py                      # all (resumable)
  Parallelism starts at --threads (10); a batch with no failures doubles it for the next
  batch (up to --max-threads, 40), a batch with failures halves it.
    poetry run python src/discovery/query_prefix_sets.py --combine            # merge, no API call

Per-range files: data/discovery/missing/<layout-id>/<model>/range_0007.json  ->  [entry, ...]
  raw/range_0007.json (next to it) holds the model's answer exactly as returned.
  Each model writes to its own folder (set it with GEMINI_MODEL); a range counts as done
  once any model has a file for it, so switching models continues where the last one stopped.
  <layout-id> is a fingerprint of the range boundaries, so a different layout gets a
  fresh folder. A failed range has no file and is retried next run. An empty array means "queried, nothing missing".
Combined file:   data/discovery/discovered_words.json  ->  {word: [entry, ...]}, sorted by word
                 (the format upload_missing_entries.py reads)
"""

import argparse
import json
import sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent.parent))

from config import settings  # noqa: E402
from discovery.prompt import SYSTEM_PROMPT, build_user_prompt  # noqa: E402
from discovery.ranges import (  # noqa: E402
    boundaries_fingerprint,
    clean_entries,
    merge_entries,
)
from gemini import ask_json, make_client  # noqa: E402
from logger import logger  # noqa: E402
from utils import load_json, save_json  # noqa: E402

sys.stdout.reconfigure(encoding="utf-8")


def next_workers(workers: int, failed: int, max_workers: int) -> int:
    """Adaptive parallelism: double after a clean batch, halve after a batch with failures."""
    if failed:
        return max(1, workers // 2)
    return min(max_workers, workers * 2)


def query_set(client, s: dict) -> tuple[int, list | None]:
    """Ask Gemini about one range. Returns (index, entries) or (index, None) on failure."""
    try:
        user_prompt = build_user_prompt(s["words"], s["range_start"], s["range_end"])
        entries = json.loads(ask_json(client, SYSTEM_PROMPT, user_prompt))
        if not isinstance(entries, list):
            raise ValueError(f"expected a JSON array, got {type(entries).__name__}")
        return s["index"], entries
    except Exception as e:
        logger.error(f"[Range #{s['index']}] {e}")
        return s["index"], None


def main():
    parser = argparse.ArgumentParser(
        description="Query Gemini per range for missing words"
    )
    parser.add_argument("--sets-file", default="data/discovery/prefix_sets.json")
    parser.add_argument("--out-dir", default="data/discovery/missing")
    parser.add_argument("--combined", default="data/discovery/discovered_words.json")
    parser.add_argument(
        "--limit", type=int, default=0, help="Max ranges this run (0 = all)"
    )
    parser.add_argument(
        "--threads", type=int, default=10, help="Parallel calls in the first batch"
    )
    parser.add_argument(
        "--max-threads", type=int, default=40, help="Ceiling for the ramp-up"
    )
    parser.add_argument("--preview-prompt", type=int, default=-1, metavar="INDEX")
    parser.add_argument(
        "--combine", action="store_true", help="Merge range files; no API call"
    )
    args = parser.parse_args()

    data = load_json(args.sets_file)
    if not data:
        sys.exit("Run generate_prefix_sets.py first.")
    sets = data["sets"]

    if args.preview_prompt >= 0:
        s = sets[args.preview_prompt]
        print(f"{SYSTEM_PROMPT}\n{'═' * 60}\n")
        print(build_user_prompt(s["words"], s["range_start"], s["range_end"]))
        return

    layout_id = boundaries_fingerprint([s["range_start"] for s in sets])
    layout_dir = Path(args.out_dir) / layout_id
    out_dir = layout_dir / settings.GEMINI_MODEL  # one folder per model
    raw_dir = out_dir / "raw"

    if args.combine:
        files = sorted(layout_dir.glob("*/range_*.json"))  # every model's files
        merged = merge_entries([load_json(f, []) for f in files])
        save_json(args.combined, merged)
        logger.info(
            f"{len(merged)} words from {len(files)}/{len(sets)} ranges -> {args.combined}"
        )
        return

    def range_file(index: int) -> Path:
        return out_dir / f"range_{index:04d}.json"

    existing = {w for s in sets for w in s["words"]}

    def is_done(index: int) -> bool:  # covered by any model
        return any(layout_dir.glob(f"*/range_{index:04d}.json"))

    todo = [s for s in sets if not is_done(s["index"])]
    todo = todo[: args.limit] if args.limit else todo
    logger.info(
        f"{len(todo)} ranges to query ({len(sets) - len(todo)} done) -> {out_dir}"
    )

    client = make_client()
    workers, failed_total, done = args.threads, 0, 0
    with ThreadPoolExecutor(max_workers=args.max_threads) as pool:
        while todo:
            batch, todo = todo[:workers], todo[workers:]
            failed = 0
            for index, raw in pool.map(lambda s: query_set(client, s), batch):
                if raw is None:
                    failed += 1
                    continue
                save_json(
                    raw_dir / range_file(index).name, raw
                )  # the model's answer, as returned
                save_json(range_file(index), clean_entries(raw, existing))
                done += 1
            failed_total += failed
            logger.info(
                f"batch of {len(batch)}: {failed} failed | done {done}, left {len(todo)} "
                f"| next batch {next_workers(workers, failed, args.max_threads)} parallel"
            )
            workers = next_workers(workers, failed, args.max_threads)
    logger.info(
        f"Done. Queried {done} ranges | failed (will retry next run): {failed_total}"
    )


if __name__ == "__main__":
    main()
