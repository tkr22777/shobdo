# scripts/

Offline tooling for building and maintaining the Shobdo dictionary database. Nothing here touches production directly — all writes go through the REST API or a local Docker stack.

---

## Structure

```
scripts/
├── python_enrichment/   — main data pipeline (see below)
├── hooks/               — git hooks (pre-commit)
└── generate-sitemap.mjs — generates sitemap.xml from the live word list
```

---

## python_enrichment/

The core pipeline for populating the dictionary. Run from this directory with `poetry run python src/...`.

### Modules

| Module | Purpose |
|--------|---------|
| `src/utils.py` | Shared `load_json` / `save_json` helpers |
| `src/config.py` | API key settings (Gemini, etc.) |
| `src/logger.py` | Colourised logging |
| `src/word_client/` | REST API client — all writes go through here |
| `src/store/` | MongoDB snapshot + rollback transaction context manager |
| `src/extraction/` | Extract word references from raw data; find words missing from the DB |
| `src/generation/` | Generate dictionary entries for missing words via Gemini, then upload |
| `src/discovery/` | Cut the local dictionary into gap-free ranges (NFC, code-point order, each range ends where the next begins) and ask Gemini what is missing from each |
| `src/cleanup/` | Classify all DB words as `VALID_ROOT` / `LIKELY_INFLECTION` / `GARBAGE` |

### Data access policy

| Operation | How |
|-----------|-----|
| Bulk reads (scan 107k words) | pymongo directly — far cheaper than 1k+ paginated API calls |
| Individual lookups | `WordClient` |
| All writes (create / update / delete) | `WordClient` via REST API — enforces validation and cache invalidation. Writes need ADMIN: set `SHOBDO_SESSION_SECRET` to the local backend's secret and the client signs an ADMIN session (localhost only, `word_client/session.py`) |

### Pipeline stages

```
extraction  →  generation  →  upload
                                  ↑
discovery   ────────────────────┘
```

1. **extraction** — find which words are referenced in data but missing from the DB
2. **generation** — call Gemini to produce meanings for each missing word; multi-worker, resumable
3. **upload** — POST generated entries to the API; resumable via progress file
4. **discovery** — independently discover missing words by querying Gemini per contiguous range; suggestions are checked and routed to the right range in code
5. **cleanup** — classify every word in the DB to flag inflections and garbage for removal

### Verify a word list, then generate entries in batches

```bash
V="--words-file words.json --label tier_a --out-dir data/discovery/verify_missing_tokens --reuse-dir data/discovery/verify"
poetry run python src/discovery/verify_words.py $=V                  # 1. judge (200 words per request)
poetry run python src/discovery/verify_words.py $=V --accepted data/discovery/verify_missing_tokens/accepted.json

G="--words-file data/discovery/verify_missing_tokens/accepted.json --out-dir data/generation/missing_tokens_a"
poetry run python src/generation/generate_entries_batch.py $=G --limit 2   # 2. try 2 requests of 50 words
poetry run python src/generation/generate_entries_batch.py $=G             #    all (resumable)
poetry run python src/generation/generate_entries_batch.py $=G --combine   #    entries.json + left_out.json
```

- `words.json`: a JSON list of words, or of `{"word", "context"}` objects. `--reuse-dir` skips words judged before; accepted = `real` with high or medium confidence.
- The prompt is `src/generation/entry_batch_prompt.md`. Every answer is checked in code (`src/generation/batch_entries.py`); a word that fails is asked once more, then listed in `left_out.json`.
- `entries.json` is `{word: [entry, ...]}`, the input of `upload_missing_entries.py`. (`$=V` is zsh; in bash write `$V`.)

### Load idioms and proverbs (Phrases)

```bash
poetry run python src/phrases/transform.py --input data/discovery/idioms/idioms.jsonl --out-dir data/phrases
# → phrases.json (API payloads) and left_out.json ({text: reason}); kept: 2+ sources, a meaning, no flag
SHOBDO_SESSION_SECRET=<secret the local backend runs with> \
poetry run python src/phrases/load.py --input data/phrases/phrases.json --progress data/phrases/load_progress.json
```

- Snapshot first, and run `data/mongodump/create-indexes.js` so the Phrases schema and indexes exist.
- Writes go through `POST /api/v1/phrases` (ADMIN). The loader signs a local ADMIN session with the backend's
  `SHOBDO_SESSION_SECRET` and refuses any host but localhost. Resumable; 409 (same text) counts as done.

### Key data files (gitignored, on disk only)

| File | Description |
|------|-------------|
| `data/generation/worker_N/` | Per-worker Gemini outputs (`entries`, `discarded`, `inflections`, `meta`) |
| `data/generated_entries.json` | Merged output ready for upload |
| `data/upload_progress.json` | Tracks uploaded words for resumption |
| `data/discovery/prefix_sets.json` | Contiguous half-open ranges over the sorted dictionary |
| `data/discovery/missing/<layout-id>/range_NNNN.json` | Gemini's missing words for one range (JSON array; `[]` = nothing missing) |
| `data/discovery/discovered_words.json` | All range files merged: sorted, unique array (`query_prefix_sets.py --combine`) |
| `data/cleanup/results/<run>/` | Classification results + progress |
| `data/mongodump/snapshots/` | MongoDB gzip snapshots |
