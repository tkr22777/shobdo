"""discovery/query_prefix_sets.py

Feeds each range from generate_prefix_sets.py to Gemini and asks which Bangla words
are missing from that range of the dictionary.

Gemini's answers are NOT trusted for range membership. Every suggestion is
NFC-normalised, checked against the whole dictionary, de-duplicated, and placed
in the range it actually belongs to by code-point comparison (see
discovery/ranges.py). A suggestion that falls outside the range it was asked
about is routed to the correct range instead of being discarded.

Data policy: reads data/discovery/prefix_sets.json and writes only local JSON
files under data/discovery/. It never connects to any database.

Run from scripts/python_enrichment/:
    # Preview prompt for range #0 without calling the API
    poetry run python src/discovery/query_prefix_sets.py --preview-prompt 0

    # Test run: query first 3 ranges
    poetry run python src/discovery/query_prefix_sets.py --limit 3

    # Full run (resumable)
    poetry run python src/discovery/query_prefix_sets.py

Input:   data/discovery/prefix_sets.json   (must have meta.ranges_complete = true)
Output:  data/discovery/discovered_words.json
Progress: data/discovery/query_progress.json  (list of completed range indices)

If the ranges change (different fingerprint), the previous output/progress files
are renamed to *.stale-<timestamp> and the run starts fresh, because old results
refer to old range indices.

Output format:
    {
      "meta": { "model": "...", "sets_queried": 42, "fingerprint": "...", ... },
      "results": {
        "0": {
          "prefix": "অ",
          "suggested": ["..."],                 <- new words inside this range
          "out_of_range": [{"word": "...", "belongs_to": 7}],
          "raw_count": 14, "rejected": 1
        }
      },
      "routed": { "0": ["..."], "7": ["..."] }  <- every new word, by the range it belongs to
    }
"""

import argparse
import json
import re
import sys
from concurrent.futures import ThreadPoolExecutor, as_completed
from datetime import datetime
from pathlib import Path

import google.generativeai as genai

sys.path.insert(0, str(Path(__file__).parent.parent))

from config import settings  # noqa: E402
from discovery.ranges import (  # noqa: E402
    boundaries_of,
    in_range,
    locate_range,
    normalize_word,
    sets_fingerprint,
)
from logger import logger  # noqa: E402
from utils import load_json, save_json  # noqa: E402

sys.stdout.reconfigure(encoding="utf-8")

genai.configure(api_key=settings.GEMINI_API_KEY)

# ── Model ─────────────────────────────────────────────────────────────────────
MODEL = "models/gemini-2.5-flash-lite"

_LATIN = re.compile(r"[A-Za-z]")

# ── Prompt ────────────────────────────────────────────────────────────────────

SYSTEM_PROMPT = """\
You are a Bangla lexicographer reviewing a dictionary for completeness.

You will be given one contiguous slice of a sorted Bangla dictionary. The slice has
an explicit range:
  range_start — where this slice begins (inclusive; "beginning" means the very
                start of the dictionary)
  range_end   — where the NEXT slice begins (exclusive; "end" means the very end
                of the dictionary)
Words are sorted by Unicode code point, so punctuation such as "-" and spaces sort
before Bangla letters.

Your task is to identify Bangla words that:
1. Genuinely exist in the Bangla language (common, literary, archaic, technical,
   colloquial, or dialectal)
2. Would be expected in a comprehensive Bangla dictionary
3. Are NOT already present in the provided list

━━━ RANGE ━━━

Look for missing words that would sort at or after range_start and strictly before
range_end. Suggestions that turn out to belong to a neighbouring slice are moved to
the right slice automatically, so stay close to the range but do not worry about the
exact boundary.

━━━ WHAT TO SUGGEST ━━━

Focus on:
- Root / base forms of words (suggest "অকিঞ্চন", not "অকিঞ্চনের")
- Words a literate Bangla speaker would recognise
- Both high-frequency everyday words and less common but legitimate entries
- Verb roots, noun forms, adjectives, particles, fixed expressions

Do NOT suggest:
- Any word already in the provided list
- Proper nouns: names of people, places, organisations, brands
- Purely inflected or derived forms whose root is already in the list
  (e.g. do not suggest "গানটি" if "গান" is already present)
- Transliterations that are not yet adopted into Bangla (no Roman letters)
- Invented, speculative, or extremely obscure words with no established usage

━━━ OUTPUT FORMAT ━━━

Return ONLY this JSON — no explanation, no markdown:
{
  "suggested": ["word1", "word2", ...],
  "count": <integer>
}

Be concise. Only include words you are confident exist in Bangla.
Stop as soon as you run out of genuine missing entries — do not pad or repeat.
If the section is well-covered, return an empty suggested list.
"""


def build_user_prompt(
    label: str, words: list[str], range_start: str, range_end: str | None
) -> str:
    """Build the per-range user message."""
    start = (
        f'"{range_start}" (inclusive)' if range_start else "beginning of the dictionary"
    )
    end = (
        f'"{range_end}" (exclusive)'
        if range_end is not None
        else "end of the dictionary"
    )
    word_list = ", ".join(f'"{w}"' for w in words)
    return (
        f"Slice around: {label}\n"
        f"Range: from {start} up to {end}\n\n"
        f"Existing words in this slice ({len(words)} words):\n"
        f"[{word_list}]\n\n"
        "What Bangla words that would fall in this range are missing from this list?"
    )


# ── Gemini call ───────────────────────────────────────────────────────────────


def query_set(
    set_index: int,
    label: str,
    words: list[str],
    range_start: str,
    range_end: str | None,
) -> tuple[int, dict]:
    """Query Gemini for one range. Returns (set_index, {"suggestions": [...]}) or an error dict."""
    model = genai.GenerativeModel(MODEL)
    generation_config = genai.types.GenerationConfig(
        temperature=0.2,
        response_mime_type="application/json",
    )
    safety_settings = {
        "HARM_CATEGORY_HARASSMENT": "BLOCK_NONE",
        "HARM_CATEGORY_HATE_SPEECH": "BLOCK_NONE",
        "HARM_CATEGORY_SEXUALLY_EXPLICIT": "BLOCK_NONE",
        "HARM_CATEGORY_DANGEROUS_CONTENT": "BLOCK_NONE",
    }

    user_prompt = build_user_prompt(label, words, range_start, range_end)

    try:
        response = model.generate_content(
            contents=[SYSTEM_PROMPT, user_prompt],
            generation_config=generation_config,
            safety_settings=safety_settings,
        )

        if not response.candidates or not response.candidates[0].content:
            logger.error(f"[Set #{set_index}] Empty response from Gemini.")
            return set_index, {"error": "empty_response"}

        raw = response.text
    except Exception as e:
        logger.error(f"[Set #{set_index}] Gemini API error: {e}")
        return set_index, {"error": str(e)}

    try:
        data = json.loads(raw)
    except json.JSONDecodeError as e:
        logger.error(f"[Set #{set_index}] JSON parse error: {e} | raw: {raw[:150]}")
        return set_index, {"error": f"json_parse: {e}"}

    return set_index, {"suggestions": list(data.get("suggested", []))}


# ── Post-processing (code, not Gemini, decides range membership) ─────────────


def post_process(
    raw: list,
    s: dict,
    boundaries: list[str],
    existing: set[str],
    seen: set[str],
) -> dict:
    """Normalise, filter, de-duplicate and place Gemini's suggestions.

    existing — every word already in the dictionary (normalised)
    seen     — words already suggested for any range (mutated here)
    """
    in_range_new: list[str] = []
    out_of_range: list[dict] = []
    rejected = 0
    for w in raw:
        if not isinstance(w, str):
            rejected += 1
            continue
        n = normalize_word(w)
        if not n or _LATIN.search(n):
            rejected += 1
            continue
        if n in existing or n in seen:
            continue  # already in the dictionary, or already suggested elsewhere
        seen.add(n)
        if in_range(n, s["range_start"], s["range_end"]):
            in_range_new.append(n)
        else:
            out_of_range.append({"word": n, "belongs_to": locate_range(boundaries, n)})
    return {
        "prefix": s["prefix"],
        "suggested": in_range_new,
        "out_of_range": out_of_range,
        "raw_count": len(raw),
        "rejected": rejected,
    }


def build_routed(results: dict) -> dict:
    """Every new word, grouped by the range it belongs to."""
    routed: dict[str, set[str]] = {}
    for idx, r in results.items():
        for w in r.get("suggested", []):
            routed.setdefault(idx, set()).add(w)
        for item in r.get("out_of_range", []):
            routed.setdefault(str(item["belongs_to"]), set()).add(item["word"])
    return {k: sorted(v) for k, v in sorted(routed.items(), key=lambda kv: int(kv[0]))}


def persist(args, results: dict, completed_set: set, fingerprint: str) -> None:
    routed = build_routed(results)
    save_json(
        args.out,
        {
            "meta": {
                "model": MODEL,
                "sets_queried": len(results),
                "fingerprint": fingerprint,
                "encoding": "NFC",
                "order": "unicode-code-point",
                "total_new_words": sum(len(v) for v in routed.values()),
            },
            "results": results,
            "routed": routed,
        },
    )
    save_json(args.progress, sorted(completed_set))


# ── Main ──────────────────────────────────────────────────────────────────────


def main():
    parser = argparse.ArgumentParser(
        description="Query Gemini per range to discover missing Bangla words"
    )
    parser.add_argument("--sets-file", default="data/discovery/prefix_sets.json")
    parser.add_argument("--out", default="data/discovery/discovered_words.json")
    parser.add_argument("--progress", default="data/discovery/query_progress.json")
    parser.add_argument(
        "--limit", type=int, default=0, help="Max ranges to query this run (0 = all)"
    )
    parser.add_argument(
        "--threads", type=int, default=10, help="Parallel Gemini calls (default: 10)"
    )
    parser.add_argument(
        "--preview-prompt",
        type=int,
        default=-1,
        metavar="SET_INDEX",
        help="Print the prompt for a range index and exit (no API call)",
    )
    parser.add_argument(
        "--dry-run",
        action="store_true",
        help="Check imports and sets file only; skip Gemini calls and writes",
    )
    args = parser.parse_args()

    if args.dry_run:
        logger.info(
            f"[DRY RUN] Imports OK. Would query Gemini ({MODEL}) across ranges in {args.sets_file}. No API calls or writes."
        )
        return

    # Load ranges
    sets_data = load_json(args.sets_file, None)
    if not sets_data:
        logger.error(
            f"Could not load {args.sets_file}. Run generate_prefix_sets.py first."
        )
        sys.exit(1)
    if not sets_data.get("meta", {}).get("ranges_complete"):
        logger.error(
            f"{args.sets_file} was not produced by the contiguous-range generator "
            "(meta.ranges_complete missing). Re-run generate_prefix_sets.py."
        )
        sys.exit(1)
    all_sets = sets_data["sets"]
    fingerprint = sets_data["meta"].get("fingerprint") or sets_fingerprint(all_sets)

    # Preview mode — just print the prompt for one range
    if args.preview_prompt >= 0:
        idx = args.preview_prompt
        if idx >= len(all_sets):
            logger.error(f"Set #{idx} does not exist (total: {len(all_sets)})")
            sys.exit(1)
        s = all_sets[idx]
        print("═" * 70)
        print(f"SYSTEM PROMPT:\n{SYSTEM_PROMPT}")
        print("═" * 70)
        print(
            f"USER PROMPT (Set #{idx}):\n"
            f"{build_user_prompt(s['prefix'], s['words'], s['range_start'], s['range_end'])}"
        )
        print("═" * 70)
        return

    # Old results refer to old range indices: set them aside if the ranges changed.
    prev = load_json(args.out, None)
    if prev is not None and prev.get("meta", {}).get("fingerprint") != fingerprint:
        stamp = datetime.now().strftime("%Y%m%d-%H%M%S")
        for p in (args.out, args.progress):
            if Path(p).exists():
                Path(p).rename(f"{p}.stale-{stamp}")
        logger.warning(
            f"Ranges changed since the previous run; old output/progress moved to "
            f"*.stale-{stamp}. Starting fresh."
        )

    # Load progress and existing results
    completed: list = load_json(args.progress, [])
    completed_set = set(completed)
    results: dict = load_json(args.out, {}).get("results", {})

    boundaries = boundaries_of(all_sets)
    sets_by_index = {s["index"]: s for s in all_sets}
    existing: set[str] = {w for s in all_sets for w in s["words"]}
    seen: set[str] = set()
    for r in results.values():
        seen.update(r.get("suggested", []))
        seen.update(item["word"] for item in r.get("out_of_range", []))

    logger.info(
        f"Loaded {len(all_sets)} ranges | "
        f"already done: {len(completed_set)} | "
        f"remaining: {len(all_sets) - len(completed_set)}"
    )

    # Build work list
    to_query = [s for s in all_sets if s["index"] not in completed_set]
    if args.limit > 0:
        to_query = to_query[: args.limit]

    total = len(to_query)
    logger.info(f"Ranges to query this run: {total} | threads: {args.threads}")

    if not total:
        logger.info("Nothing to do.")
        return

    log_interval = max(1, min(50, total // 10))
    save_interval = max(10, min(100, total // 5))

    processed = 0
    errors = 0
    total_suggested = 0

    with ThreadPoolExecutor(max_workers=args.threads) as executor:
        futures = {
            executor.submit(
                query_set,
                s["index"],
                s["prefix"],
                s["words"],
                s["range_start"],
                s["range_end"],
            ): s["index"]
            for s in to_query
        }

        for future in as_completed(futures):
            set_idx = futures[future]
            try:
                idx, result = future.result()
            except Exception as e:
                logger.error(f"Unhandled exception for set #{set_idx}: {e}")
                errors += 1
                processed += 1
                continue

            if "error" in result:
                errors += 1
            else:
                processed_result = post_process(
                    result["suggestions"],
                    sets_by_index[idx],
                    boundaries,
                    existing,
                    seen,
                )
                results[str(idx)] = processed_result
                completed_set.add(idx)
                total_suggested += len(processed_result["suggested"]) + len(
                    processed_result["out_of_range"]
                )

            processed += 1

            if processed % log_interval == 0 or processed == total:
                logger.info(
                    f"[{processed}/{total}] ranges done | "
                    f"new words so far: {total_suggested} | errors: {errors}"
                )

            if processed % save_interval == 0:
                persist(args, results, completed_set, fingerprint)
                logger.info("Progress saved.")

    # Final save
    persist(args, results, completed_set, fingerprint)

    logger.info(
        f"Done — ranges queried: {len(results)} | "
        f"new words: {total_suggested} | errors: {errors}"
    )


if __name__ == "__main__":
    main()
