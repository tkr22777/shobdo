// Indexes the app relies on. Run against the Dictionary database after every data load:
//   mongosh --quiet Dictionary create-indexes.js
// A restore with --drop removes indexes that are not in the dump, so each load path runs this.
// Lookups and prefix search filter on status and spelling (WordStoreMongoImpl).
db.Words.createIndex({ status: 1, spelling: 1 });
