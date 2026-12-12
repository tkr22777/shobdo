# MongoDB Data Management

## Directory layout

```
data/mongodump/
├── Dictionary.gz        — committed seed: restored automatically on first Docker start
├── init-mongo.sh        — Docker entrypoint script (mounted by docker-compose): restore + indexes
├── create-indexes.js    — indexes the app relies on; every load path runs it
├── README.md            — this file
└── snapshots/           — point-in-time snapshots (not committed to git)
    ├── <timestamp>_<label>/
    │   ├── Dictionary.gz
    │   └── meta.json
    └── ...
```

---

## How the committed seed works

`docker-compose.yml` mounts two paths into the `mongo` container:

```yaml
volumes:
  - "../data/mongodump:/mongoshobdodump"
  - "../data/mongodump/init-mongo.sh:/docker-entrypoint-initdb.d/init-mongo.sh:ro"
```

MongoDB's Docker entrypoint runs every script in `/docker-entrypoint-initdb.d/`
**only when `/data/db` is empty** (i.e. on the very first start of a fresh volume).
`init-mongo.sh` restores `Dictionary.gz` into the `Dictionary` database, so a fresh
local environment is automatically seeded with the full dictionary without any manual
steps.

**This means:** if you `docker-compose down` and back up, the restore does NOT re-run
because `/data/db` already has data. To force a fresh seed, remove the Docker volume
first (`docker volume rm <volume>` or `docker-compose down -v`), or run `make restore-seed` to reload the seed
into the running container (it replaces the local data and creates the indexes).

---

## Snapshots

Snapshots are point-in-time `.gz` archives created and managed by the Python
`SnapshotStore` (at `scripts/python_enrichment/src/store/snapshot.py`).

### Create a snapshot

```bash
cd scripts/python_enrichment

# Default label
poetry run python src/store/snapshot.py --label pre-cleanup

# List all snapshots
poetry run python src/store/snapshot.py --list
```

Snapshots are saved to `data/mongodump/snapshots/<timestamp>_<label>/Dictionary.gz`
alongside a `meta.json` with label, timestamp, db name, and file size.

Snapshots are **gitignored** — they live on disk only.

### Restore a snapshot

```bash
# Restore a specific snapshot into the running local container
poetry run python src/store/snapshot.py --restore 2026-03-20_15-55-04_post-foreign-script-cleanup

# Or use the shell script directly (bypasses Python):
./data/mongodump/restore.sh   # ← does not exist; use SnapshotStore
```

---

## Updating the committed seed

After a significant data change (bulk import, cleanup run, etc.), update
`Dictionary.gz` so the next fresh Docker start seeds the correct data:

```bash
# 1. Take a snapshot of the current local DB
cd scripts/python_enrichment
poetry run python src/store/snapshot.py --label <descriptive-label>

# 2. Copy the new snapshot over the committed seed
cp data/mongodump/snapshots/<snapshot-id>/Dictionary.gz data/mongodump/Dictionary.gz

# 3. Commit Dictionary.gz (tracked by Git LFS: install it once with `git lfs install`)
git add data/mongodump/Dictionary.gz
git commit -m "data: update committed seed — <reason>"
```

---

## Syncing to Atlas (production)

Atlas is the production MongoDB. After verifying local changes, sync by restoring
the current snapshot directly into Atlas via `mongorestore`:

```bash
ATLAS_URI="mongodb+srv://<user>:<password>@shobdocluster.vvlqhjq.mongodb.net"

mongorestore \
  --uri "$ATLAS_URI" \
  --archive=data/mongodump/Dictionary.gz \
  --gzip \
  --drop

# --drop removes indexes that are not in the dump, so create them again
mongosh "$ATLAS_URI/Dictionary" --quiet data/mongodump/create-indexes.js
```

> **Warning:** `--drop` removes the existing Atlas collection before restoring.
> Always verify local state first. The current committed seed is the source of truth.

---

## Current state

| Snapshot | Words | Date | Notes |
|----------|-------|------|-------|
| `Dictionary.gz` (seed, **Git LFS**) | 158,059 active words (+2,185 soft-deleted); 7,195 phrases | 2026-12-12 | 2026-12-06 seed + the Phrases collection (4,555 idioms, 2,640 proverbs) |
| `snapshots/2026-12-12_12-56-10_with-phrases` | 158,059 words, 7,195 phrases | 2026-12-12 | Source of current seed (not committed) |
| `snapshots/2026-12-06_20-08-16_external-dictionary-words` | 158,059 active | 2026-12-06 | Previous seed (not committed) |
| `snapshots/2026-12-05_10-55-41_deduped-unique-indexes` | 150,524 active | 2026-12-05 | Previous seed (not committed) |
| `snapshots/2026-11-30_19-02-03_nfc-text-and-corrected-spellings` | 148,075 active | 2026-11-30 | Previous seed (not committed) |
| `snapshots/2026-03-20_15-55-04_post-foreign-script-cleanup` | 107,908 | 2026-03-20 | Previous seed (not committed) |
| `snapshots/atlas_post_upload.gz` | 107,943 | 2026-03-05 | Pre-cleanup reference |

### Git LFS

`Dictionary.gz` is stored with **Git LFS** (see `.gitattributes`), so each seed update adds a small pointer to git history instead of
~30 MB. Install it before cloning (`brew install git-lfs && git lfs install`); without it the file is a tiny text pointer and
`mongorestore` fails. After cloning without LFS run `git lfs pull`.

### What the 2026-12-12 seed adds

- **Phrases** (new collection): 7,195 idioms (4,555) and proverbs (2,640) from open collections (Wiktionary, Wikiquote,
  Wikisource and open datasets), each found in at least two of them; meanings, examples and sources kept. Not
  human-reviewed. Built by `scripts/python_enrichment/src/phrases/` and loaded through `POST /api/v1/phrases`.
- The dump keeps the Phrases `$jsonSchema` validator; `create-indexes.js` adds the indexes after a restore.
- The seed holds Words, Phrases, UserRequests and Analytics.

### What the 2026-12-06 seed adds

- **7,535 words** listed in at least two other open Bangla word lists but missing here: judged `real` by the Gemini verifier
  (hidden controls), entries written in batches with the same prompt as below, loaded through the REST API. Not human-reviewed.
- The seed now holds only `Words`, `UserRequests` and `Analytics` (no local test data such as `WordTests`).

### What the 2026-12-05 seed adds

- **2,498 words (2,533 meanings)** that the dictionary's own text used but had no entry for: collected by a throwaway script,
  judged `real` by the Gemini verifier, entries written by `gemini-4-argon` in batches (`src/generation/generate_entries_batch.py`)
  and loaded through the REST API. Not human-reviewed.
- **49 same-word pairs merged**: entries that differed only by an invisible character or a double space. The plain spelling was
  kept, the 52 meanings it lacked were moved over, and the other copy is `status: DELETED`.
- **Indexes** (`create-indexes.js`): one ACTIVE entry per spelling (unique), and a unique index on the word `id`.

### What the 2026-11-30 seed contains

- **148,075 active words** = the 107,908 previous words, minus 2,136 entries merged away, plus **41,772 words** discovered and **531
  corrected spellings** (#143) added.
- **Unicode duplicates merged (#140):** words stored in both forms of ড় ঢ় য় (precomposed vs nukta) were merged into one entry
  (union of the meanings; synonyms/antonyms unioned); the extra 2,136 documents are kept with `status: DELETED` (the app ignores them).
  All text (spellings, meanings, examples, synonyms, antonyms) is NFC. The backend normalises lookups to NFC (PR #142).
- **41,772 words (45,478 meanings) added** through the REST API of a local backend: proposed by `gemini-4-argon` for every gap of the
  dictionary, then judged `real` (high/medium confidence) by a second Gemini prompt with hidden controls. Each has a meaning, part of
  speech, example sentence, synonyms and antonyms. They are **not human-reviewed**.
- Also in this seed: 1,052 words repaired in place (digits, `<eng>` markup, Devanagari -> Bengali) and NFC on every text field.
- Known gaps: ~11% of the discovered words were flagged invented/misspelling/proper noun and were not imported; ~1,422 words still have
  non-Bengali characters in meanings/synonyms/antonyms (#144, decision parked) and a static pass for missing reciprocal synonyms (#145)
  is still to do.
