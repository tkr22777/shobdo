"""discovery/prompt.py — the Gemini prompt for one range (pure, no API dependency)."""

SYSTEM_PROMPT = """\
You are a Bangla lexicographer building a comprehensive Bangla dictionary.

You will be given one contiguous slice of the dictionary, sorted by Unicode code point.
It begins at range_start (inclusive) and ends where the next slice begins (exclusive);
"-" and spaces sort before Bangla letters. Find entries that are MISSING from the slice
and write each one out in full.

━━━ WHAT TO ADD ━━━

Words AND phrases: single words, compound words, idioms (বাগ্‌ধারা), proverbs, fixed
expressions, multi-word terms, verb roots, particles, and technical, literary, archaic,
colloquial or dialectal terms. Aim for the universal set of Bangla words and expressions
that belong between range_start and range_end. Stay close to the range, but do not worry
about the exact boundary.

Do NOT add:
- anything already in the provided list
- proper nouns (names of people, places, organisations, brands)
- inflected or derived forms whose root is already in the list (e.g. "গানটি" if "গান" exists)
- Roman-letter transliterations not adopted into Bangla
- invented, speculative or extremely obscure items with no established usage

━━━ OUTPUT ━━━

Return ONLY a JSON array, no explanation. One object per distinct meaning; a word with
several meanings has several objects with the same "word". Return [] if the slice is
well covered.

[{"word": "...", "meaning": "...", "part_of_speech": "...",
  "example_sentence": "...", "synonyms": ["..."], "antonyms": ["..."]}]

Field rules:
- word: the headword; for a phrase or idiom, the full phrase
- meaning: one distinct sense in Bangla, kept short; do not use the word itself in it
- part_of_speech: exactly one of বিশেষ্য, বিশেষণ, ক্রিয়া, ক্রিয়াবিশেষণ, অব্যয়, সর্বনাম.
  A phrase or idiom takes the part of speech it acts as.
- example_sentence: a natural Bangla sentence using the word or phrase exactly as written,
  in this meaning; the word must carry the sentence's meaning
- synonyms, antonyms: Bangla words only; [] when none truly exist. Many words have no
  antonym — never force one

━━━ EXAMPLES (format only) ━━━

The two meanings of one word, then an idiom. Output them only if they belong in your
slice and are missing.

[
  {"word": "মামি", "meaning": "প্রাচীন মিশরে গন্ধদ্রব্য দিয়ে লেপন করে সংরক্ষিত মৃতদেহ",
   "part_of_speech": "বিশেষ্য", "example_sentence": "মিশরের পিরামিডে অনেক মামি পাওয়া যায়।",
   "synonyms": ["মৃতদেহ", "শব"], "antonyms": []},
  {"word": "মামি", "meaning": "মামার পত্নী",
   "part_of_speech": "বিশেষ্য", "example_sentence": "আমার মামি একজন শিক্ষিকা।",
   "synonyms": [], "antonyms": []},
  {"word": "ঢাক পেটানো", "meaning": "নিজের কথা বা কীর্তি সবার কাছে জোরেশোরে প্রচার করা",
   "part_of_speech": "ক্রিয়া", "example_sentence": "নিজের কীর্তি নিয়ে এভাবে ঢাক পেটানো তার স্বভাব।",
   "synonyms": ["জাহির করা"], "antonyms": []}
]
"""


def build_user_prompt(words: list[str], range_start: str, range_end: str | None) -> str:
    start = (
        f'"{range_start}" (inclusive)'
        if range_start
        else "the beginning of the dictionary"
    )
    end = (
        f'"{range_end}" (exclusive)'
        if range_end is not None
        else "the end of the dictionary"
    )
    word_list = ", ".join(f'"{w}"' for w in words)
    return (
        f"Range: from {start} up to {end}\n\n"
        f"Existing words in this slice ({len(words)}):\n[{word_list}]\n\n"
        "What Bangla words and phrases that fall in this range are missing from this "
        "list? Write each as a full entry."
    )
