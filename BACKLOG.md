# Shobdo — Backlog

Feature ideas, technical debt, and future improvements.
GitHub issues are the source of truth — this file is a human-readable summary.

---

## Next up (priority order, 2026-12-04)

1. **Search quick wins** (#148): ranking, input escaping and a warmed cache are done in the backend; still open: search all Ridmik candidates (frontend).
2. **Phonetic folding** (#148, 2–3 days): `rishi`/`hrishi` and near-miss spellings find the word; needs a search key per word.
3. **My words page** (#150): built (beta); still open: confirm login works on production (#85), remove likes when their word is deleted.
4. **Study mode** (#151, 2–3 days): flashcards first, timed game later.
5. **Data polish** (#144 remainder, then #145): foreign text in synonym lists; reciprocal synonyms.

---

## Active / In Progress

### [ ] Inflection data pipeline — #86
**Backend + UI inflection code was removed** to simplify the app (no words had inflection data).
The last version with it is commit `225e19f`: `git show 225e19f:application/shobdo-app/app/word/WordLogic.java`
(also `Inflection`/`InflectionIndex` objects, `PUT /words/:id/inflections`, the `InflectionIndex` lookup
fallback in `GET /bn/word/:spelling`, and `client/react/src/components/InflectionSection.jsx`).
`scripts/python_enrichment` `WordClient.add_inflections()` now has no endpoint to call.
Before re-adding, see the API gaps: batch/partial writes, delete, auth on the write route.
1. Run Gemini enrichment to generate `inflections.json` for ~107k words
2. Write bulk upload script (doesn't exist yet)
3. Upload to Atlas via `PUT /api/v1/words/:id/inflections`

### [ ] Configure Google OAuth credentials — #85
All backend + frontend plumbing is done. Just needs real credentials:
- Create OAuth Client ID at Google Cloud Console
- Set `VITE_GOOGLE_CLIENT_ID` + `SHOBDO_GOOGLE_CLIENT_ID` in local env and Render

---

## Data & Discovery

### [ ] Word discovery script — #87
Redesigned: ranges are now contiguous and gap-free (NFC + code-point order, each range ends where
the next begins, set size 50, local dataset only). Model `gemini-4-argon` (chosen after the model comparison below). Each range's missing words go to their own file; `--combine` merges them.
**Full run not done yet** — next: data cleaning (#140, deferred), then
`--preview` the ranges, try 1–2 ranges, check the prompt doesn't pad, then the full run (~700 ranges).
Phrases/idioms are in. Hold-out recall tests (hide 20% of a span, see what the model rediscovers): smaller ranges
find more (flash-lite: 450w 0.8% → 75w 7.8% → 25w ~12%) and repeat passes help (high run-to-run variance).
**Model comparison** (5 groups, same hidden words, ranges of 100 and 25): flash-lite old prompt 10.2%, new prompt
9.8% (the prompt change did nothing at default thinking), flash-lite + thinking HIGH 14.8%, **gemini-3.8-flash 32.1%,
gemini-4-argon 38.1%**. Time/call: 2 s, 2 s, 18 s, 131 s, 34 s; 3.8-flash burns ~12.7k thinking tokens/call.
Stronger models also add many more "extras" (not in the dictionary), some invented or compositional (e.g. kritrim X);
agreement across runs separates them: hidden words were found by >=2 of 3 runs 81-92% of the time vs 41-57% for
extras → keep only words proposed in >=2 passes (or add a verification pass). Argon intro price ($2/$10 per M tokens)
ends 2026-11-30 ($4/$20 after). Timeout raised to 180 s. **First full run done (2026-11-30)**: all 2,116 ranges of 50 words. Argon did ranges 0-1189 (27,835 new words,
24/range, 0 empty ranges); it was meant to stop at 100 but ran unattended to 1,190 before I stopped it. gemini-3.5-flash-lite
did 1190-2115 (4,381 new words, 4.9/range, 111 empty) — about 5x fewer, so the last ~44% of the dictionary is thinly
covered; redo with Argon if wanted (needs a --redo flag: a range counts as done once any model has a file).
Outputs: data/discovery/missing/<layout>/<model>/range_NNNN.json (+ raw/), combined 32,216 words in
discovered_words.json. **Flash-lite part redone with Argon (2026-11-30)**: flash-lite's 926 ranges were archived (data/discovery/archive/, not deleted)
and rerun with Argon: 22,451 words (24.2/range, 5.1x flash-lite's 4,381). Argon re-found 50% of the flash words the verifier
called 'real' but only 1% of those it called 'invented' — independent support for the verdicts. All 2,116 ranges are now
Argon: 50,285 candidate words / 54,267 entries in discovered_words.json (+48% on the 105,772-word dictionary). All 50,285 discovered words are now judged (2026-11-30): real 83.3% (41,891; 36,625 high / 5,196 medium / 70 low confidence),
not_idiom 4.9%, invented 4.4%, misspelling 4.4%, inflected 1.8%, proper_noun 1.1%. The alphabetical tail judged last was
cleaner (88% real). Controls stable: real dictionary entries judged 'real' 51%, corrupted fakes 1%.
**Seed updated (2026-11-30, on master):** `data/mongodump/Dictionary.gz` = 148,075 active words (107,908 - 2,136 merged Unicode duplicates
+ 41,772 discovered + 531 corrected spellings (#143); 2,136 soft-deleted docs kept), all text NFC, stored with **Git LFS**. The #140 data merge is done (union of meanings);
the backend NFC lookup is PR #142 (not merged yet). **Git history was rewritten** (PDF, old Words.bson and all old seed versions removed):
a fresh clone is ~20 MB of git objects + 32 MB LFS (was 164 MB). Backup bundle of the old history: ~/shobdo-backup-pre-rewrite/ (delete once you are
sure). GitHub's repo-size figure may stay high until GitHub runs gc, because its hidden refs/pull/* still hold the old history.

**Seed updated again (2026-12-05):** 150,524 active words. Added 2,498 words that the dictionary's own text used but had no entry for
(28,054 candidates found by a throwaway script; the 3,718 strongest were re-judged by the verifier, 2,510 accepted, entries written in
batches of 50). Merged 49 pairs of entries that differed only by an invisible character or a double space. `create-indexes.js` now makes
ACTIVE spellings unique and indexes the word `id`. Still open from that list: tiers B and C (~24,000 candidates, noisier).

### [ ] Inflected forms stored as separate entries — #164
Parked for separate work. About 12,000 entries are another entry plus a case or plural ending (`বাঁশের` next to `বাঁশ`); the rough
count includes false hits. Nothing deleted. Needs a checked list approved before any removal.

### [x] Add corrected spellings/roots suggested for rejected words — 143
Done 2026-11-30. 3,119 rejected words came with a suggested spelling/root; 621 of the suggestions were not in the dictionary. A second
Gemini prompt (with hidden controls) judged 538 real (high/medium); entries were generated with the few-shot prompt and 531 words were added
through the API (1 turned out to be an inflection, 6 were discarded as not real). They are in the seed and are not human-reviewed.

### [ ] Check all words for non-Bengali characters — 144
After the merge/import/dump round: scan every ACTIVE word (spelling, meaning, example, pronunciation, synonyms, antonyms) for non-Bengali
characters (other scripts, Latin, digits, odd symbols; ZWJ/ZWNJ and hyphen/space/punctuation are legitimate). The API only checks the
spelling for some scripts. **Done so far:** NFC applied to all text fields (657 words); 1,052 words repaired in place (digits, `<eng>` markup, Devanagari -> Bengali). **Still
open (decision parked):** ~2,165 findings in ~1,422 words, mostly Latin or foreign-script text inside meanings, synonyms and antonyms, plus
~140 spellings with punctuation/digits; ZWJ/ZWNJ are legitimate. The one-off scanner/fixer scripts were removed from the repo (see git history,
src/cleanup/non_bengali_check.py); nothing is deleted without the owner's confirmation.

### [ ] Static pass for missing reciprocal synonym/antonym links — 145
After the merge/import/dump round. No AI: if A lists B and B does not list A, propose the link, choosing B's meaning by static evidence
(same part of speech; single meaning, or shared synonyms). Feasibility (current data): 286,405 one-way synonym links (91% of links into
words), 102,976 antonym; plus ~69k synonym targets that are not words (candidate headwords, see #143 pipeline). Source is noisy
(e.g. দীর্ঘ -> 'উট'), so: report-first, tiers, human spot-check before applying anything.

### [ ] Clean up intermediary/analysis files — 146
LAST in the queue, after the DB is clean and #143/#144/#145 are done (they still need some of the data). Delete only what this work created,
from an explicit list approved first: scripts/python_enrichment/data/discovery (~190 MB of the 783 MB in data/, ~6.7k files in Dropbox),
older snapshots, /tmp scripts/logs and the /tmp/shobdo-nfc worktree, the shobdo-data-mongo container, merged local branches; decide about
~/shobdo-analytics-private (visitor IPs). Never touch the supabase_* containers (another project). Optionally archive results outside Dropbox first.

### [ ] Data bug: Unicode-form duplicates in Words — #140
Deferred. 2,113 words are stored in more than one Unicode form of ড় ঢ় য় (2,136 extra entries; 107,908 → 105,772
after NFC). They are **not copies** — 1,739 of 2,090 pairs have completely different meanings — so the fix is a
merge (union of meanings), not a delete. The site's keyboard types the precomposed form and the backend matches
exactly, so users see only the entry matching their keyboard. Also 8,487 non-NFC spellings overall.
Plan: fix on the LOCAL dataset first (+ backend NFC normalisation on lookup/search/create), then production.
Full analysis, numbers and open decisions are in #140. Do this before the full word-discovery run (#87).

---

## Search & Discovery

### [ ] Autocomplete / typeahead — #89
New endpoint: `GET /api/v1/words/suggest?q=<prefix>` → dropdown while typing.

### [ ] Phonetic folding for search suggestions — #148
Parked. Searching a word like Rishi/Hrishi suggested a different word: only the top Ridmik transliteration is searched, by an unescaped
prefix regex with no ranking (production has a `{status, spelling}` index; local/seed does not). Plan: (1) a folded phonetic search key per word (ই/ঈ, শ/ষ/স, ন/ণ, ঋ≈রি, ...) matched
against the folded input, with a local-first data migration; (2) search all Ridmik candidates; (3) create the indexes at startup and escape the
input; (4) ranking (exact, shorter, popular; demote phrases); (5) edit-distance "did you mean" fallback. Related: #89.

### [ ] Fuzzy / phonetic search
Handle common typos and near-spellings (e.g. "আমর" → "আমার").

### [ ] Search by meaning
Full-text search across definition text. MongoDB `$text` index on `meanings.*.text`.

---

## Infrastructure

### [ ] Re-enable Redis caching — #88
`WordCache` is implemented. Redis is in docker-compose (commented out). Just re-enable.

### [ ] API rate limiting — #90
No rate limiting exists. Start with Nginx `limit_req_zone` — no code changes needed.

### [ ] Move session storage to Redis
Before scaling to multiple backend instances. Current signed-cookie sessions can't
be server-side revoked. Redis already in docker-compose.

### [ ] Health check improvements
`/api/v1/health` should return DB + Redis connectivity status, not a static response.

### [ ] Address Dependabot security alerts — #70
GitHub flagged 15 vulnerabilities (1 critical, 7 high, 7 moderate) as of 2026-03-19.
See: https://github.com/tkr22777/shobdo/security/dependabot

---

## Learning & Personalisation

### [x] My words page — liked words for logged-in users — #150
Built as a beta: the "পছন্দের শব্দ" page (footer link, masthead link, account block in settings) lists the liked words with one meaning,
newest first, with unlike and open-word actions; `GET /api/v1/likes/words` returns them in one call. A user can like at most 200 words.
Still open: a like whose word is deleted later keeps its place under the limit; sign-in on production (#85). It is also the word source
for study mode (#151).

### [ ] Study mode — random self-study of words and meanings — #151
Parked. Flashcards (reveal the meaning, "knew it / didn't") and/or a timed multiple-choice game (e.g. 60 s, 4 meanings, distractors from the same
part of speech, score, streak, review of missed words). Word source: all words or the user's liked words (#150). Start anonymous with
localStorage; per-user scores later. Needs a batch endpoint for N random words with distractors. Caveat: ~41k words are AI-added and not
human-reviewed, so decide whether the game prefers curated words.

Backend for the timed game is done: 40 questions in 2 minutes, stored tests (`/api/v1/tests`, ADMIN) and attempts (`/api/v1/test-attempts`,
anyone; history for signed-in users). Still open: the game screens, flashcards, a curated word list, a rate limit on starting attempts (#90).

---

## Content & Moderation

### [ ] Vulgarity classification + user filter
Add a `vulgarityLevel` field to the Word schema (e.g. `NONE`, `MILD`, `EXPLICIT`).
- **Data**: classify existing 107k words via AI (fits naturally into the cleanup pipeline)
- **Backend**: store level on Word; filter out `EXPLICIT` (or configurable threshold) in search results when requested
- **Settings**: toggle in সেটিংস page — "অশ্লীল শব্দ দেখাও / লুকাও"; preference saved to localStorage
- **Default**: explicit words hidden by default

---

## UX / Polish

### [ ] Mobile apps with the dictionary stored on the phone — #177
Parked; may be tackled later. Wrap the React app with Capacitor for iPhone and Android (nearly all frontend code shared) and keep the
words in a local database: about 28 MB to download, 122 MB on the phone. Needs a local data source behind `api.js`, the search ranking
in shared JavaScript, native Google sign-in plus Sign in with Apple, and store accounts. Order: offline mode on the website first, then
Android, then iPhone.

### [ ] PWA install prompt — surface "Add to Home Screen"
PWA manifest + service worker are already in place (app is installable).
Add an in-app install prompt so users on mobile are actively nudged to save
the app to their home screen rather than relying on the browser's buried menu.

---

## Data Schema

### [ ] Richer word schema
Add `pronunciation` (IPA), `difficulty`, `register` (formal/colloquial/archaic)
to the Meaning object.

---

## Done (for reference)

- [x] Google Sign-In backend + frontend plumbing (needs credentials — see #85)
- [x] Multi-role user system (USER / REVIEWER / ADMIN / OWNER)
- [x] ~~Inflection support~~ — built, then removed to simplify the app (no data was ever loaded); to re-add, see #86
- [x] Random word pool — O(1) surprise serving, 2000-word in-memory pool
- [x] Word enrichment pipeline — 107,943 words in Atlas (was 42,545)
- [x] Contribution UI — new word form, inline meaning edit, my submissions
- [x] Reviewer approval UI
- [x] Word of the Day — date-seeded, same word for all users on a given day
- [x] OG preview cards for social bots (word URLs)
- [x] PWA support — installable on iOS and Android
- [x] Remove GitHub repo link from footer
- [x] Clickable synonym / antonym tags
- [x] Custom domain — shobdo.info live on Render
- [x] React + Vite frontend migration
- [x] Sitemap (107,944 URLs)
- [x] partOfSpeech badge on meanings
