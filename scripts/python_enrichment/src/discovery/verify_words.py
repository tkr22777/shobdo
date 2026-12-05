"""discovery/verify_words.py

Collects the words each model proposed (data/discovery/missing/<layout>/<model>/), then has
Gemini judge them with a different prompt (discovery/verify.py): real, misspelling, invented,
inflected, proper_noun, not_idiom or unsure. Hidden controls (real dictionary words and
corrupted fakes) are mixed into every batch. Nothing is removed or changed: results are
written to data/discovery/verify/ only.

Run from scripts/python_enrichment/:
    poetry run python src/discovery/verify_words.py --limit 3     # try 3 batches
    poetry run python src/discovery/verify_words.py               # all (resumable)
    poetry run python src/discovery/verify_words.py --report      # compare, no API call

Any word list (a JSON list of words, or of objects with "word" or "token"):
    poetry run python src/discovery/verify_words.py --words-file words.json --label tier_a \
        --out-dir data/discovery/verify_missing_tokens --reuse-dir data/discovery/verify
    ... --accepted data/discovery/verify_missing_tokens/accepted.json   # no API call
  --reuse-dir: words already judged there are not sent again. --accepted writes the items
  judged real with high or medium confidence, as they were in the words file.

Candidates: data/discovery/candidates.json  ->  {model: [word or phrase, ...]}
Per batch:  data/discovery/verify/<model>/batch_0007.json (items, raw answer, verdicts).
A batch whose answer is incomplete gets no file and is retried next run. Words already
judged are skipped, so the batch size can change between runs.
"""

import argparse
import sys
import zlib
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent.parent))

from discovery.ranges import boundaries_fingerprint, prepare_words  # noqa: E402
from discovery.verify import (  # noqa: E402
    SYSTEM_PROMPT,
    accepted_words,
    build_items,
    build_user_prompt,
    parse_verdicts,
    summarize,
)
from gemini import ask_json, make_client  # noqa: E402
from logger import logger  # noqa: E402
from utils import load_json, save_json  # noqa: E402

sys.stdout.reconfigure(encoding="utf-8")


def collect_candidates(layout_dir: Path) -> dict[str, list[str]]:
    """{model: sorted unique words proposed by that model}."""
    out = {}
    for model_dir in sorted(p for p in layout_dir.iterdir() if p.is_dir()):
        words = {
            e["word"] for f in model_dir.glob("range_*.json") for e in load_json(f, [])
        }
        out[model_dir.name] = sorted(words)
    return out


def already_verified(model_dir: Path) -> tuple[set[str], int]:
    """Candidate words judged in earlier batches, and the next free batch number."""
    files = sorted(model_dir.glob("batch_*.json"))
    words = {
        i["word"] for f in files for i in load_json(f)["items"] if i["control"] is None
    }
    return words, max((int(f.stem.split("_")[1]) for f in files), default=-1) + 1


def item_word(item) -> str:
    return item if isinstance(item, str) else item.get("word") or item.get("token")


def candidate_verdicts(*dirs: Path) -> dict[str, dict]:
    """{word: verdict} for every candidate (not control) judged under the given
    folders; a later folder wins."""
    out = {}
    for f in (f for d in dirs for f in sorted(d.glob("*/batch_*.json"))):
        batch = load_json(f)
        for item, verdict in zip(batch["items"], batch["verdicts"]):
            if item["control"] is None:
                out[item["word"]] = verdict
    return out


def write_accepted(items: list, verdicts: dict[str, dict], path: str) -> None:
    words = [item_word(i) for i in items]
    judged = [verdicts[w] for w in words if w in verdicts]
    keep = accepted_words(judged)
    save_json(path, [i for i in items if item_word(i) in keep])
    counts = Counter(f"{v['verdict']}/{v.get('confidence', '')}" for v in judged)
    logger.info(
        f"{len(keep)} accepted of {len(judged)} judged ({len(words) - len(judged)} "
        f"not judged yet) -> {path} | {dict(counts.most_common())}"
    )


def verify_batch(
    client, model: str, index: int, items: list[dict]
) -> tuple[str, int, dict | None]:
    words = [i["word"] for i in items]
    try:
        raw = ask_json(client, SYSTEM_PROMPT, build_user_prompt(words))
    except Exception as e:
        logger.error(f"[{model} batch {index}] {e}")
        return model, index, None
    verdicts = parse_verdicts(raw, words)
    if any(v["verdict"] == "missing" for v in verdicts):
        logger.error(f"[{model} batch {index}] incomplete answer; will retry")
        return model, index, None
    return (
        model,
        index,
        {
            "model": model,
            "batch": index,
            "items": items,
            "raw": raw,
            "verdicts": verdicts,
        },
    )


def report(out_dir: Path) -> None:
    batches = [load_json(f) for f in sorted(out_dir.glob("*/batch_*.json"))]
    for group, counts in sorted(summarize(batches).items()):
        total = sum(counts.values())
        row = "  ".join(f"{v} {n} ({n / total:.0%})" for v, n in counts.most_common())
        print(f"{group:28s} n={total:6d}  {row}")


def main():
    parser = argparse.ArgumentParser(
        description="Judge candidate words with a second prompt"
    )
    parser.add_argument("--sets-file", default="data/discovery/prefix_sets.json")
    parser.add_argument("--missing-dir", default="data/discovery/missing")
    parser.add_argument("--candidates", default="data/discovery/candidates.json")
    parser.add_argument("--out-dir", default="data/discovery/verify")
    parser.add_argument(
        "--batch-size", type=int, default=200, help="Candidates per call"
    )
    parser.add_argument(
        "--controls",
        type=int,
        default=10,
        help="Real and fake controls per call (each)",
    )
    parser.add_argument("--threads", type=int, default=20)
    parser.add_argument(
        "--limit", type=int, default=0, help="Max batches this run (0 = all)"
    )
    parser.add_argument(
        "--report", action="store_true", help="Compare verdicts; no API call"
    )
    parser.add_argument("--words-file", help="Verify this word list instead")
    parser.add_argument("--label", default="words", help="Folder for --words-file")
    parser.add_argument("--reuse-dir", help="Skip words already judged in this folder")
    parser.add_argument("--accepted", help="Write the accepted items; no API call")
    args = parser.parse_args()
    out_dir = Path(args.out_dir)

    if args.report:
        return report(out_dir)

    reuse = [Path(args.reuse_dir)] if args.reuse_dir else []
    if args.words_file:
        items = load_json(args.words_file) or sys.exit(f"No words in {args.words_file}")
        if args.accepted:
            verdicts = candidate_verdicts(*reuse, out_dir)
            return write_accepted(items, verdicts, args.accepted)

    sets = load_json(args.sets_file) or sys.exit("Run generate_prefix_sets.py first.")
    dictionary = prepare_words([w for s in sets["sets"] for w in s["words"]])
    if args.words_file:
        reused = candidate_verdicts(*reuse)
        words = list(dict.fromkeys(item_word(i) for i in items))
        candidates = {args.label: [w for w in words if w not in reused]}
        logger.info(
            f"{len(words)} words, {len(words) - len(candidates[args.label])} reused"
        )
    else:
        layout_id = boundaries_fingerprint([s["range_start"] for s in sets["sets"]])
        layout_dir = Path(args.missing_dir) / layout_id
        candidates = collect_candidates(layout_dir)
        save_json(args.candidates, candidates)
        logger.info(
            f"candidates: { {m: len(w) for m, w in candidates.items()} } -> {args.candidates}"
        )

    known = set(dictionary) | {w for ws in candidates.values() for w in ws}
    todo = []
    for model, words in candidates.items():
        verified, first = already_verified(
            out_dir / model
        )  # earlier batches may have another size
        remaining = [w for w in words if w not in verified]
        for n, start in enumerate(range(0, len(remaining), args.batch_size)):
            index = first + n
            items = build_items(
                remaining[start : start + args.batch_size], dictionary, known,
                args.controls, args.controls, seed=zlib.crc32(f"{model}:{index}".encode()),
            )  # fmt: skip
            todo.append((model, index, items))
    todo = todo[: args.limit] if args.limit else todo
    logger.info(f"{len(todo)} batches to verify")

    client, done = make_client(), 0
    with ThreadPoolExecutor(max_workers=args.threads) as pool:
        for model, index, result in pool.map(lambda t: verify_batch(client, *t), todo):
            if result:
                save_json(out_dir / model / f"batch_{index:04d}.json", result)
                done += 1
                if done % 20 == 0:
                    logger.info(f"{done}/{len(todo)} batches done")
    logger.info(f"Done. {done}/{len(todo)} batches saved; failed ones retry next run.")


if __name__ == "__main__":
    main()
