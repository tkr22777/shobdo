# Shobdo — Backlog

Feature ideas, technical debt, and future improvements.
GitHub issues are the source of truth — this file is a human-readable summary.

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
the next begins, set size 150, local dataset only). Model `gemini-3.5-flash-lite` (3.8-flash was
overloaded; 2.5 models are gone). Each range's missing words go to their own file; `--combine` merges them.
**Full run not done yet** — next: data cleaning (#140, deferred), then
`--preview` the ranges, try 1–2 ranges, check the prompt doesn't pad, then the full run (~700 ranges).
Phrases/idioms are in. Recall test (hide 20% of a span, see what the model rediscovers): 450-word ranges 0.8%,
150-word 2.2%, 75-word 7.8% per run (two runs merged: 1.1% / 3.3% / 11.7%) — **smaller ranges find more**, and
repeat passes help (high run-to-run variance). Second test on 200-word spans (per pass): 200 → 4.0%, 100 → 6.5%,
50 → 7.5%, 40 → 11%, 25 → 12.5%; 3 passes at 25 → 22.5% (small sample, ±5 pts). But the 1.7k-token system prompt
dominates cost, so recall per token is flat/inverted: next idea is several small ranges per request, or a
shorter/cached prompt. Set size is still 150 in code. **Billing:** 12/120 calls failed with 402 "prepayment
credits are depleted" — check AI Studio billing before the full run. 429/5xx now retry with backoff.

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

## Content & Moderation

### [ ] Vulgarity classification + user filter
Add a `vulgarityLevel` field to the Word schema (e.g. `NONE`, `MILD`, `EXPLICIT`).
- **Data**: classify existing 107k words via AI (fits naturally into the cleanup pipeline)
- **Backend**: store level on Word; filter out `EXPLICIT` (or configurable threshold) in search results when requested
- **Settings**: toggle in সেটিংস page — "অশ্লীল শব্দ দেখাও / লুকাও"; preference saved to localStorage
- **Default**: explicit words hidden by default

---

## UX / Polish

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
- [x] Inflection support — backend schema, API, frontend UI (no data yet — see #86)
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
