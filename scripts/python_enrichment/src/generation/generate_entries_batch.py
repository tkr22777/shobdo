"""generation/generate_entries_batch.py

Asks Gemini for dictionary entries, many words per request. The prompt is the file
entry_batch_prompt.md next to this script; every answer is checked in code
(generation/batch_entries.py). Writes only local JSON; never touches a database.

Run from scripts/python_enrichment/:
    poetry run python src/generation/generate_entries_batch.py \
        --words-file data/discovery/verify_missing_tokens/accepted.json \
        --out-dir data/generation/missing_tokens_a --limit 2       # try 2 requests
    ... (same, without --limit)                                     # all (resumable)
    ... --combine                                                   # merge, no API call

Words file: a JSON list of words, or of objects {"word" or "token", "context"}.
Per request: <out-dir>/batch_0007.json = the words asked, the raw answer, token usage,
  seconds, and the checked result (entries / declined / failed with the reason).
  A rerun reads these files and asks only for words that are not finished. A word that
  fails a check is asked once more in a later batch, then left out. A request that
  errors writes no file and is retried next run; an HTTP 4xx (key, credit, quota)
  stops the run at once.
--combine writes <out-dir>/entries.json  ->  {word: [entry, ...]} (the format
  upload_missing_entries.py reads) and <out-dir>/left_out.json (declined and failed words).
"""

import argparse
import fcntl
import os
import sys
import time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent.parent))

from config import settings  # noqa: E402
from discovery.query_prefix_sets import next_workers  # noqa: E402
from gemini import ask_json_with_usage, make_client  # noqa: E402
from generation.batch_entries import (  # noqa: E402
    build_user_message,
    check_answer,
    combine,
    is_fatal,
    plan,
    split_batches,
    word_of,
)
from logger import logger  # noqa: E402
from utils import load_json, save_json  # noqa: E402

sys.stdout.reconfigure(encoding="utf-8")

PROMPT_FILE = Path(__file__).with_name("entry_batch_prompt.md")


def load_batches(out_dir: Path) -> list[dict]:
    """Every finished request, oldest first."""
    return [load_json(f) for f in sorted(out_dir.glob("batch_*.json"))]


def save_batch(out_dir: Path, batch: dict) -> None:
    """Write through a temporary file, so a crash never leaves half a batch file."""
    path = out_dir / f"batch_{batch['batch']:04d}.json"
    tmp = path.with_suffix(".tmp")
    save_json(tmp, batch)
    os.replace(tmp, path)


def request_batch(client, prompt: str, index: int, items: list) -> dict:
    """One request. Returns the batch record, or {"error", "fatal"} when it failed."""
    words = [word_of(i) for i in items]
    started = time.monotonic()
    try:
        raw, usage = ask_json_with_usage(client, prompt, build_user_message(items))
    except Exception as e:
        logger.error(f"[batch {index}] {e}")
        return {"batch": index, "error": str(e), "fatal": is_fatal(e)}
    return {
        "batch": index,
        "model": settings.GEMINI_MODEL,
        "words": words,
        "seconds": round(time.monotonic() - started, 1),
        "usage": usage,
        "raw": raw,
        "result": check_answer(raw, words),
    }


def generate(client, prompt, items, out_dir, batch_size, workers, max_workers, limit):
    """Send batches until nothing is pending. Returns False if a fatal error stopped it."""
    by_word = {word_of(i): i for i in items if word_of(i)}
    batches = load_batches(out_dir)
    next_index = max((b["batch"] for b in batches), default=-1) + 1
    errored: set[str] = set()  # request failed this run: left for the next run
    sent = 0
    with ThreadPoolExecutor(max_workers=max_workers) as pool:
        while True:
            state = plan(list(by_word), [b["result"] for b in batches])
            todo = split_batches(
                [w for w in state["pending"] if w not in errored], batch_size
            )[:workers]
            if limit:
                todo = todo[: limit - sent]
            if not todo:
                break
            jobs = [
                (next_index + n, [by_word[w] for w in ws]) for n, ws in enumerate(todo)
            ]
            next_index += len(jobs)
            sent += len(jobs)
            failed, fatal = 0, False
            for (_, job_items), batch in zip(
                jobs, pool.map(lambda j: request_batch(client, prompt, *j), jobs)
            ):
                if "error" in batch:
                    failed += 1
                    fatal = fatal or batch["fatal"]
                    errored.update(word_of(i) for i in job_items)
                    continue
                save_batch(out_dir, batch)
                batches.append(batch)
                r = batch["result"]
                logger.info(
                    f"[batch {batch['batch']}] {len(batch['words'])} words in "
                    f"{batch['seconds']}s: {len(r['entries'])} ok, "
                    f"{len(r['declined'])} declined, {len(r['failed'])} failed"
                )
            if fatal:
                logger.error("The API refused the request (HTTP 4xx). Stopping.")
                return False
            workers = next_workers(workers, failed, max_workers)
    state = plan(list(by_word), [b["result"] for b in batches])
    logger.info(
        f"Sent {sent} requests. Done {len(state['done'])}/{len(by_word)} words | "
        f"pending {len(state['pending'])} | given up {len(state['given_up'])}"
    )
    return True


def write_combined(items: list, out_dir: Path) -> None:
    batches = load_batches(out_dir)
    results = [b["result"] for b in batches]
    words = [word_of(i) for i in items if word_of(i)]
    state = plan(words, results)
    entries = {w: e for w, e in combine(results).items() if w in set(words)}
    declined = {w: d for r in results for w, d in r["declined"].items()}
    save_json(out_dir / "entries.json", entries)
    save_json(
        out_dir / "left_out.json",
        {
            "declined": {w: declined[w] for w in sorted(declined)},
            "failed": state["given_up"],
            "pending": state["pending"],
        },
    )
    logger.info(
        f"{len(entries)} words with entries, {len(declined)} declined, "
        f"{len(state['given_up'])} failed, {len(state['pending'])} pending -> {out_dir}"
    )


def main():
    parser = argparse.ArgumentParser(description="Generate entries in batches")
    parser.add_argument("--words-file", required=True)
    parser.add_argument("--out-dir", required=True)
    parser.add_argument("--batch-size", type=int, default=50, help="Words per request")
    parser.add_argument(
        "--workers", type=int, default=4, help="Parallel requests at the start"
    )
    parser.add_argument(
        "--max-workers", type=int, default=8, help="Ceiling for the ramp-up"
    )
    parser.add_argument(
        "--limit", type=int, default=0, help="Max requests this run (0 = all)"
    )
    parser.add_argument("--prompt-file", default=str(PROMPT_FILE))
    parser.add_argument(
        "--combine", action="store_true", help="Merge batch files; no API call"
    )
    args = parser.parse_args()
    out_dir = Path(args.out_dir)
    items = load_json(args.words_file) or sys.exit(f"No words in {args.words_file}")

    if args.combine:
        return write_combined(items, out_dir)

    out_dir.mkdir(parents=True, exist_ok=True)
    with open(out_dir / ".lock", "w") as lock:
        try:  # released by the system when the process ends, even after a crash
            fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except OSError:
            sys.exit(f"Another run is already writing to {out_dir}.")
        prompt = Path(args.prompt_file).read_text(encoding="utf-8")
        ok = generate(
            make_client(), prompt, items, out_dir,
            args.batch_size, args.workers, max(args.workers, args.max_workers), args.limit,
        )  # fmt: skip
    if not ok:
        sys.exit(1)


if __name__ == "__main__":
    main()
