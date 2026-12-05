"""discovery/verify.py — judge candidate words with a second prompt (pure logic, no I/O).

Each batch mixes the candidates with hidden controls: real dictionary words (should be
judged real) and corrupted fakes (should not). The controls show how far the verdicts
can be trusted.
"""

import json
import random
from collections import Counter

from discovery.ranges import normalize_word

VERDICTS = (
    "real",
    "misspelling",
    "invented",
    "inflected",
    "proper_noun",
    "not_idiom",
    "unsure",
)

SYSTEM_PROMPT = """\
You are a strict Bangla lexicographer checking a list of candidate dictionary entries
(words and phrases). For each candidate decide whether it is an established Bangla word or
phrase that a standard dictionary or real Bangla writing would contain.

Be skeptical. Many candidates are plausible-sounding inventions: newly formed compounds that
nobody actually uses, misspellings of real words, or ordinary word combinations that are not
fixed expressions. Only say "real" when you recognise it as genuinely used Bangla.

Verdicts (choose exactly one):
- real: an established word, compound, idiom or fixed expression
- misspelling: a wrong spelling of a real word (give the correct spelling in "correct")
- invented: a plausible-looking form that is not an actual Bangla word or phrase
- inflected: only an inflected or derived form of another word (give the root in "correct")
- proper_noun: a name of a person, place, group, organisation or brand
- not_idiom: an ordinary combination of words, not a fixed expression or idiom
- unsure: you cannot tell

Examples:
  "চোখে ধুলো দেওয়া"  -> real (idiom: to deceive)
  "বাড়িতে"           -> inflected, correct "বাড়ি"
  "আমেরিকা"          -> proper_noun
  "সুন্দর বাড়ি"      -> not_idiom
  "কুসুমগন্ধিমানতা"    -> invented

Return ONLY a JSON array with one object per candidate, in the same order, copying "word"
exactly as given:
[{"word": "...", "verdict": "...", "confidence": "high|medium|low",
  "gloss": "<meaning in at most 8 Bangla words if real, else empty>",
  "correct": "<correct spelling or root if misspelling/inflected, else empty>"}]
"""


def build_user_prompt(words: list[str]) -> str:
    return "Candidates:\n" + "\n".join(f"{i}. {w}" for i, w in enumerate(words, 1))


_CONSONANTS = [chr(c) for c in range(0x0995, 0x09BA)]
_VOWEL_SIGNS = [chr(c) for c in range(0x09BE, 0x09CD)]


def make_fake(word: str, rng: random.Random, known: set[str]) -> str | None:
    """Corrupt one interior letter of *word* into another of the same kind.

    Returns a string that is not in *known*, or None if none was found.
    """
    spots = [
        i
        for i in range(1, len(word) - 1)
        if word[i] in _CONSONANTS or word[i] in _VOWEL_SIGNS
    ]
    for _ in range(20):
        if not spots:
            return None
        i = rng.choice(spots)
        pool = _CONSONANTS if word[i] in _CONSONANTS else _VOWEL_SIGNS
        fake = word[:i] + rng.choice([c for c in pool if c != word[i]]) + word[i + 1 :]
        if fake not in known:
            return fake
    return None


def build_items(
    candidates: list[str],
    dictionary: list[str],
    known: set[str],
    n_real: int,
    n_fake: int,
    seed: int,
) -> list[dict]:
    """Candidates plus hidden controls, shuffled. Items: {"word", "control"} where control is
    None for a candidate, "real" for a dictionary word, "fake" for a corrupted one."""
    rng = random.Random(seed)
    items = [{"word": w, "control": None} for w in candidates]
    items += [{"word": w, "control": "real"} for w in rng.sample(dictionary, n_real)]
    singles = [w for w in dictionary if " " not in w and len(w) >= 4]
    fakes: set[str] = set()
    while len(fakes) < n_fake:
        fake = make_fake(rng.choice(singles), rng, known | fakes)
        if fake:
            fakes.add(fake)
    items += [{"word": w, "control": "fake"} for w in sorted(fakes)]
    rng.shuffle(items)
    return items


def parse_verdicts(raw: str, asked: list[str]) -> list[dict]:
    """Match an answer to the words that were asked. An unanswered word gets verdict
    "missing"; an unknown verdict becomes "unsure"."""
    try:
        data = json.loads(raw)
    except (TypeError, ValueError):
        data = []
    answers = {}
    for a in data if isinstance(data, list) else []:
        if isinstance(a, dict) and isinstance(a.get("word"), str):
            answers.setdefault(normalize_word(a["word"]), a)
    out = []
    for word in asked:
        a = answers.get(normalize_word(word))
        if a is None:
            out.append({"word": word, "verdict": "missing"})
            continue
        verdict = a.get("verdict")
        out.append(
            {
                "word": word,
                "verdict": verdict if verdict in VERDICTS else "unsure",
                "confidence": (
                    a.get("confidence")
                    if a.get("confidence") in ("high", "medium", "low")
                    else ""
                ),
                "gloss": (
                    normalize_word(a["gloss"])
                    if isinstance(a.get("gloss"), str)
                    else ""
                ),
                "correct": (
                    normalize_word(a["correct"])
                    if isinstance(a.get("correct"), str)
                    else ""
                ),
            }
        )
    return out


def accepted_words(verdicts: list[dict]) -> set[str]:
    """Words judged real with high or medium confidence."""
    return {
        v["word"]
        for v in verdicts
        if v["verdict"] == "real" and v.get("confidence") in ("high", "medium")
    }


def summarize(batches: list[dict]) -> dict[str, Counter]:
    """Verdict counts per group: each model's candidates, plus the two control groups."""
    groups: dict[str, Counter] = {}
    for b in batches:
        for item, v in zip(b["items"], b["verdicts"]):
            group = (
                b["model"] if item["control"] is None else f"control:{item['control']}"
            )
            groups.setdefault(group, Counter())[v["verdict"]] += 1
    return groups
