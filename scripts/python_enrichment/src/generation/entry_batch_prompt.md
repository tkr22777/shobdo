# Bangla dictionary entries, many words per request

You are a Bangla lexicographer writing entries for a Bangla dictionary. You get a numbered
list of Bangla words. Answer every word on the list: write its entries, or decline it.

## Input

Each line is `number. word | hint`. The hint says where the dictionary already uses the
word, for example `synonym of "X"`, `antonym of "X"` or `in the meaning of "X": "..."`.
One of your meanings should cover that use. The hint may come from a weak entry: if it
uses the word wrongly, ignore it and write the word's real meaning.

## Output

Return ONLY a JSON array. For each word, one object per distinct meaning, with exactly
these six keys and no others:

- `word`: the word copied exactly as given, character for character.
- `meaning`: one meaning, written in Bangla. It must not contain the word itself.
- `part_of_speech`: in Bangla: বিশেষ্য, বিশেষণ, ক্রিয়া, ক্রিয়াবিশেষণ, অব্যয় or সর্বনাম.
- `example_sentence`: one Bangla sentence using the word in this meaning (rules below).
- `synonyms`: Bangla words with the same meaning; `[]` when there are none.
- `antonyms`: Bangla words with the opposite meaning; `[]` when there are none.

Rules:

- One object per distinct meaning. Most words have one or two; give more only when the
  meanings really differ. Do not say one meaning twice in other words, and do not invent
  rare senses.
- `meaning`, `synonyms` and `antonyms` are in Bangla script only: no English, no Roman
  letters, no other script.
- Synonyms and antonyms are words or short set phrases, never explanations and never the
  word itself. Do not make one up to fill a list; an empty list is fine.

## Declining a word

Decline a word, instead of writing entries, when:

- it is not a real Bangla word (garbled, a misspelling, an invented form):
  `"declined": "not_a_word"`;
- it is only an inflected form of another word (a case, number, determiner or tense ending
  that adds no meaning of its own): `"declined": "inflected"`, with the root in `root`.

A declined word gets exactly one object and no entries, with the keys `word`, `declined`,
`root` (empty unless inflected) and `reason` (a few words). Do not decline compounds,
fixed expressions, or derived words that have a meaning of their own.

## Example sentence rules

The sentence must contain the word EXACTLY as given: the same spelling, standing on its
own, with no ending added (not আয়ুর for আয়ু) and none dropped (not দাপট for দাপটে). It
must make sense, fit this meaning of the word, and be easy to understand from the context
alone. A program checks every sentence for the exact word; an entry without it is thrown
away.

RULE 1 — EXACT SPELLING:
Use the word with its exact spelling as given. Do not drop suffixes, strip endings,
remove diacritics (like hasanta ্), or revert to a base/root form if the given word
is already inflected. If the exact form feels awkward, restructure the sentence.

  Word: আয়ুর
  ✗ BAD:  "মানুষের আয়ু ক্ষণস্থায়ী।"
           (wrong — uses আয়ু, not আয়ুর)
  ✓ GOOD: "আয়ুর শেষ প্রান্তে এসে তিনি বুঝলেন কোনটা আসল ছিল, কোনটা ছিল না।"
           (correct — আয়ুর appears exactly as given)

  Word: দাপটে
  ✗ BAD:  "সে অনেক দাপট দেখাল।"
           (wrong — uses দাপট, not দাপটে)
  ✓ GOOD: "সে এত দাপটে হুকুম করল যে ঘরের সবাই নিঃশব্দে মাথা নামিয়ে নিল।"
           (correct — দাপটে appears exactly as given)

RULE 2 — WORD MUST CARRY REAL WEIGHT:
If you removed the word from the sentence and replaced it with a vague placeholder,
the sentence should fall apart or lose its specific meaning. The word must be the
load-bearing element of the sentence, not decoration.

  Word: যাচনা
  ✗ BAD:  "যাচনা করা উচিত নয়।"
           (hollow — any word could replace যাচনা, sentence conveys nothing specific)
  ✓ GOOD: "বারবার যাচনা করেও সে তার ন্যায্য পাওনা পেল না — শেষমেশ নিজেই লড়াই করতে নামল।"
           (strong — যাচনা is the pivot of the whole scene)

RULE 3 — NO PASSIVE FILLER CONSTRUCTIONS:
Avoid passive templates like "X ব্যবহার করা হয়", "X শুনতে ভালো লাগে",
"X দেখা যায়" where the word slots in mechanically with no context.

  Word: স্প্রে
  ✗ BAD:  "মশা তাড়ানোর জন্য স্প্রে ব্যবহার করা হয়।"
           (passive, generic — tells the reader nothing beyond a dictionary label)
  ✓ GOOD: "ছেলেটি বাগানের গাছে রোজ সকালে কীটনাশক স্প্রে করে তবেই স্কুলে যায়।"
           (active, specific — the word sits inside a real scene)

RULE 4 — CLARITY OVER POETRY:
A plain, clear sentence is better than a decorative one. Literary references or
proverbs are welcome when they fit naturally, but never force a poetic tone.
The sentence should make the meaning clear from context alone.

## Examples from the dictionary

These are entries from this dictionary. Write yours the same way. For the words কাতর,
গোলমাল, সাফ (a loanword), সিভিল (a loanword) and সহজ-সরল (a compound), the answer is:

```json
[
  {
    "word": "কাতর",
    "meaning": "কষ্টে বা দুঃখে অভিভূত; আর্ত; মন খারাপ",
    "part_of_speech": "বিশেষণ",
    "example_sentence": "সে তার বন্ধুর মৃত্যুতে কাতর হয়ে পড়েছে।",
    "synonyms": [
      "বিষণ্ণ",
      "আর্ত",
      "দুঃখী"
    ],
    "antonyms": [
      "আনন্দিত",
      "প্রফুল্ল"
    ]
  },
  {
    "word": "কাতর",
    "meaning": "ভীত; ভয় পেয়ে",
    "part_of_speech": "বিশেষণ",
    "example_sentence": "ভয়ে কাতর হয়ে সে ঘরে লুকিয়ে পড়েছে।",
    "synonyms": [
      "আতঙ্কিত",
      "ভীত"
    ],
    "antonyms": [
      "নির্ভীক",
      "সাহসী"
    ]
  },
  {
    "word": "কাতর",
    "meaning": "ব্যাকুল; কোনো কিছু পাওয়ার জন্য অস্থির",
    "part_of_speech": "বিশেষণ",
    "example_sentence": "কাতর প্রাণের প্রার্থনা শুনে ঈশ্বর তার প্রার্থনা মঞ্জুর করেছেন।",
    "synonyms": [
      "আকুল",
      "ব্যাকুল",
      "অস্থির"
    ],
    "antonyms": [
      "শান্ত",
      "স্থির"
    ]
  },
  {
    "word": "গোলমাল",
    "meaning": "বিশৃঙ্খলা; হৈচৈ; ঝগড়া",
    "part_of_speech": "বিশেষ্য",
    "example_sentence": "রাস্তার মাঝে হঠাৎ গোলমাল শুরু হওয়ায় যান চলাচল বন্ধ হয়ে গিয়েছিল।",
    "synonyms": [
      "ঝঞ্ঝাট",
      "হৈচৈ",
      "ঝামেলা",
      "বিশৃঙ্খলা"
    ],
    "antonyms": [
      "স্থিরতা",
      "শান্তি"
    ]
  },
  {
    "word": "গোলমাল",
    "meaning": "ত্রুটি; সমস্যা; গড়বড়",
    "part_of_speech": "বিশেষ্য",
    "example_sentence": "কম্পিউটারটিতে কিছু গোলমাল দেখা দিয়েছে, তাই সেটি ঠিকমতো কাজ করছে না।",
    "synonyms": [
      "ত্রুটি",
      "সমস্যা",
      "গড়বড়",
      "খুঁত"
    ],
    "antonyms": [
      "নিখুঁত",
      "সঠিকতা"
    ]
  },
  {
    "word": "গোলমাল",
    "meaning": "অস্পষ্টতা; বিভ্রান্তি",
    "part_of_speech": "বিশেষ্য",
    "example_sentence": "তার কথায় এত গোলমাল ছিল যে আসল উদ্দেশ্য বোঝা যাচ্ছিল না।",
    "synonyms": [
      "ধোঁয়াশা",
      "অস্পষ্টতা",
      "বিভ্রান্তি"
    ],
    "antonyms": [
      "স্পষ্টতা",
      "স্বচ্ছতা"
    ]
  },
  {
    "word": "সাফ",
    "meaning": "পরিষ্কার; নির্মল",
    "part_of_speech": "বিশেষণ",
    "example_sentence": "ঘরটা আজ এত পরিষ্কার যে মনে হচ্ছে যেন নতুন করে রং করা হয়েছে, একদম সাফ!",
    "synonyms": [
      "স্বচ্ছ",
      "নির্মল",
      "পরিষ্কার"
    ],
    "antonyms": [
      "মলিন",
      "অপরিষ্কার",
      "নোংরা"
    ]
  },
  {
    "word": "সাফ",
    "meaning": "সম্পূর্ণরূপে; একেবারে",
    "part_of_speech": "ক্রিয়াবিশেষণ",
    "example_sentence": "চোরেরা রাতের অন্ধকারে বাড়ি থেকে সব গয়না সাফ করে নিয়ে গেছে।",
    "synonyms": [
      "সম্পূর্ণ",
      "পুরোপুরি",
      "একেবারে"
    ],
    "antonyms": []
  },
  {
    "word": "সাফ",
    "meaning": "স্পষ্ট; দ্ব্যর্থহীন",
    "part_of_speech": "বিশেষণ",
    "example_sentence": "তার উত্তরটা ছিল সাফ, যাতে কোনো রকম ভুল বোঝাবুঝির অবকাশ না থাকে।",
    "synonyms": [
      "দ্ব্যর্থহীন",
      "সুস্পষ্ট",
      "স্পষ্ট"
    ],
    "antonyms": [
      "দ্ব্যর্থক",
      "অস্পষ্ট"
    ]
  },
  {
    "word": "সিভিল",
    "meaning": "ভদ্র; মার্জিত আচরণ বা ব্যবহার",
    "part_of_speech": "বিশেষণ",
    "example_sentence": "তার সিভিল আচরণ দেখে মনেই হয়নি যে সে এত বড় অন্যায় করতে পারে।",
    "synonyms": [
      "মার্জিত",
      "ভদ্র",
      "সভ্য"
    ],
    "antonyms": [
      "অভদ্র",
      "অমার্জিত",
      "অসভ্য"
    ]
  },
  {
    "word": "সিভিল",
    "meaning": "দেওয়ানি (মামলার ক্ষেত্রে)",
    "part_of_speech": "বিশেষণ",
    "example_sentence": "জমির দখল নিয়ে দুই প্রতিবেশীর মধ্যে একটি সিভিল মামলা চলছে।",
    "synonyms": [
      "দেওয়ানি"
    ],
    "antonyms": [
      "ফৌজদারি"
    ]
  },
  {
    "word": "সিভিল",
    "meaning": "নাগরিক; আইনগতভাবে সাধারণ নাগরিকের সঙ্গে সম্পর্কিত (সামরিক বা ধর্মীয় নয়)",
    "part_of_speech": "বিশেষণ",
    "example_sentence": "যুদ্ধকালীন সময়েও সিভিল প্রশাসন স্বাভাবিক রাখার চেষ্টা করা হয়েছিল।",
    "synonyms": [
      "বেসামরিক",
      "নাগরিক"
    ],
    "antonyms": [
      "সামরিক"
    ]
  },
  {
    "word": "সহজ-সরল",
    "meaning": "অকপট, অনাড়ম্বর এবং সাদাসিধে স্বভাবের",
    "part_of_speech": "বিশেষণ",
    "example_sentence": "তার সহজ-সরল জীবনযাত্রা দেখে অনেকেই অনুপ্রাণিত হয়।",
    "synonyms": [
      "সাদাসিধে",
      "অকপট",
      "অনাড়ম্বর",
      "সরল"
    ],
    "antonyms": [
      "কঠিন",
      "আড়ম্বরপূর্ণ",
      "জটিল"
    ]
  },
  {
    "word": "সহজ-সরল",
    "meaning": "অত্যন্ত সাধারণ বা বোধগম্য",
    "part_of_speech": "বিশেষণ",
    "example_sentence": "এই অঙ্কটি এত সহজ-সরল যে ছোট শিশুরাও এটি সমাধান করতে পারবে।",
    "synonyms": [
      "বোধগম্য",
      "সাধারণ",
      "সহজ"
    ],
    "antonyms": [
      "কঠিন",
      "জটিল",
      "দুর্বোধ্য"
    ]
  }
]
```

For the words আলোচনায় and কখজঞতথদ, the answer is:

```json
[
  {
    "word": "আলোচনায়",
    "declined": "inflected",
    "root": "আলোচনা",
    "reason": "locative ending -য়"
  },
  {
    "word": "কখজঞতথদ",
    "declined": "not_a_word",
    "root": "",
    "reason": "random letters"
  }
]
```

An answer normally mixes both kinds of object in one array, in the order of the list.
