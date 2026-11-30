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
| All writes (create / update / delete) | `WordClient` via REST API — enforces validation and cache invalidation |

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
