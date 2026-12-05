// Indexes the app relies on. Run against the Dictionary database after every data load:
//   mongosh --quiet Dictionary create-indexes.js
// A restore with --drop removes indexes that are not in the dump, so each load path runs this.

// Lookups and prefix search filter on status and spelling (WordStoreMongoImpl).
db.Words.createIndex({ status: 1, spelling: 1 });

// One ACTIVE entry per spelling. Soft-deleted entries keep their spelling, so the rule covers
// ACTIVE ones only. The collection is Bengali-only; with a second language this becomes
// {language, spelling}.
db.Words.createIndex({ spelling: 1 },
  { unique: true, partialFilterExpression: { status: "ACTIVE" }, name: "unique_active_spelling" });

// Lookups by the word id (meanings, likes); without it each one scans the whole collection.
db.Words.createIndex({ id: 1 }, { unique: true, name: "unique_id" });
