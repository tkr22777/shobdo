"""discovery/query_prefix_sets.py

Asks Gemini, range by range, which Bangla words are missing, and routes every new
word to the range it really belongs to (code decides, not Gemini — see ranges.py).
Reads data/discovery/prefix_sets.json; writes only local JSON; never touches a database.

Run from scripts/python_enrichment/:
    poetry run python src/discovery/query_prefix_sets.py --preview-prompt 0   # no API call
    poetry run python src/discovery/query_prefix_sets.py --limit 3            # try 3 ranges
    poetry run python src/discovery/query_prefix_sets.py                      # all (resumable)

Output:   data/discovery/discovered_words.json  {"fingerprint", "routed": {"<range>": [words]}}
Progress: data/discovery/query_progress.json     [completed range indices]
If the ranges change, delete both files to start over (the fingerprint won't match).
"""

import argparse
import json
import sys
from concurrent.futures import ThreadPoolExecutor, as_completed
from pathlib import Path

import google.generativeai as genai

sys.path.insert(0, str(Path(__file__).parent.parent))

from config import settings  # noqa: E402
from discovery.prompt import SYSTEM_PROMPT, build_user_prompt  # noqa: E402
from discovery.ranges import boundaries_fingerprint, route_suggestions  # noqa: E402
from logger import logger  # noqa: E402
from utils import load_json, save_json  # noqa: E402

sys.stdout.reconfigure(encoding="utf-8")

MODEL = "models/gemini-2.5-flash-lite"
SAVE_EVERY = 25


def query_set(s: dict) -> tuple[int, list | None]:
    """Ask Gemini about one range. Returns (index, suggestions) or (index, None) on failure."""
    try:
        response = genai.GenerativeModel(MODEL).generate_content(
            contents=[
                SYSTEM_PROMPT,
                build_user_prompt(s["words"], s["range_start"], s["range_end"]),
            ],
            generation_config=genai.types.GenerationConfig(
                temperature=0.2, response_mime_type="application/json"
            ),
        )
        return s["index"], json.loads(response.text).get("suggested", [])
    except Exception as e:
        logger.error(f"[Range #{s['index']}] {e}")
        return s["index"], None


def main():
    parser = argparse.ArgumentParser(
        description="Query Gemini per range for missing words"
    )
    parser.add_argument("--sets-file", default="data/discovery/prefix_sets.json")
    parser.add_argument("--out", default="data/discovery/discovered_words.json")
    parser.add_argument("--progress", default="data/discovery/query_progress.json")
    parser.add_argument(
        "--limit", type=int, default=0, help="Max ranges this run (0 = all)"
    )
    parser.add_argument("--threads", type=int, default=10)
    parser.add_argument("--preview-prompt", type=int, default=-1, metavar="INDEX")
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

    genai.configure(api_key=settings.GEMINI_API_KEY)
    boundaries = [s["range_start"] for s in sets]
    fingerprint = boundaries_fingerprint(boundaries)
    state = load_json(args.out) or {"fingerprint": fingerprint, "routed": {}}
    if state.get("fingerprint") != fingerprint:
        sys.exit(
            f"Ranges changed since the last run. Delete {args.out} and {args.progress}."
        )

    routed = state["routed"]
    completed = set(load_json(args.progress, []))
    existing = {w for s in sets for w in s["words"]}
    seen = {w for words in routed.values() for w in words}

    todo = [s for s in sets if s["index"] not in completed]
    todo = todo[: args.limit] if args.limit else todo
    logger.info(f"{len(todo)} ranges to query ({len(completed)} already done)")

    def save():
        save_json(
            args.out, {"model": MODEL, "fingerprint": fingerprint, "routed": routed}
        )
        save_json(args.progress, sorted(completed))

    errors = 0
    with ThreadPoolExecutor(max_workers=args.threads) as pool:
        for n, future in enumerate(
            as_completed([pool.submit(query_set, s) for s in todo]), 1
        ):
            index, raw = future.result()
            if raw is None:
                errors += 1
                continue
            for k, words in route_suggestions(raw, boundaries, existing, seen).items():
                routed.setdefault(str(k), []).extend(words)
            completed.add(index)
            if n % SAVE_EVERY == 0:
                save()
                logger.info(
                    f"[{n}/{len(todo)}] new words: {len(seen)} | errors: {errors}"
                )
    save()
    logger.info(f"Done. New words: {len(seen)} | errors: {errors}")


if __name__ == "__main__":
    main()
