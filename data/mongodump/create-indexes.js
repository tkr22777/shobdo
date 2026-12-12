// Collections, schemas and indexes the app relies on. Run against the Dictionary database after every
// data load (safe to run again):
//   mongosh --quiet Dictionary create-indexes.js
// A restore with --drop removes indexes that are not in the dump, so each load path runs this.

// ---------------------------------------------------------------- Words

// Lookups and prefix search filter on status and spelling (WordStoreMongoImpl).
db.Words.createIndex({ status: 1, spelling: 1 });

// One ACTIVE entry per spelling. Soft-deleted entries keep their spelling, so the rule covers
// ACTIVE ones only. The collection is Bengali-only; with a second language this becomes
// {language, spelling}.
db.Words.createIndex({ spelling: 1 },
  { unique: true, partialFilterExpression: { status: "ACTIVE" }, name: "unique_active_spelling" });

// Lookups by the word id (meanings, likes); without it each one scans the whole collection.
db.Words.createIndex({ id: 1 }, { unique: true, name: "unique_id" });

// ---------------------------------------------------------------- Phrases (idioms and proverbs)
// Documents are phrase.objects.Phrase (backend); keep this schema and that class in step.
// Fields the base class MongoEntity writes (creatorId, ...) may be null.

const optionalString = { bsonType: ["string", "null"] };
const stringList = { bsonType: ["array", "null"], items: { bsonType: "string" } };

const phraseSchema = {
  bsonType: "object",
  required: ["id", "text", "kind", "status", "meanings", "words"],
  additionalProperties: false,
  properties: {
    _id: { bsonType: "objectId" },
    id: { bsonType: "string", pattern: "^PHR-" },
    text: { bsonType: "string", minLength: 1 },
    kind: { enum: ["IDIOM", "PROVERB"] },
    status: { enum: ["ACTIVE", "DELETED"] },
    meanings: {
      bsonType: "array",
      minItems: 1,
      items: {
        bsonType: "object",
        required: ["text"],
        additionalProperties: false,
        properties: { text: { bsonType: "string", minLength: 1 }, source: optionalString },
      },
    },
    literalMeaning: optionalString,
    examples: stringList,
    variants: stringList,
    words: { bsonType: "array", minItems: 1, items: { bsonType: "string" } },
    sources: {
      bsonType: ["array", "null"],
      items: {
        bsonType: "object",
        additionalProperties: false,
        properties: { name: optionalString, url: optionalString, license: optionalString },
      },
    },
    creatorId: optionalString,
    creationDate: optionalString,
    deleterId: optionalString,
    deletionDate: optionalString,
  },
};

if (db.getCollectionNames().includes("Phrases")) {
  db.runCommand({ collMod: "Phrases", validator: { $jsonSchema: phraseSchema }, validationLevel: "strict" });
} else {
  db.createCollection("Phrases", { validator: { $jsonSchema: phraseSchema }, validationLevel: "strict" });
}

// Lookups by id.
db.Phrases.createIndex({ id: 1 }, { unique: true, name: "unique_id" });

// One ACTIVE phrase per text; also serves prefix search on the text when no kind is given.
db.Phrases.createIndex({ text: 1 },
  { unique: true, partialFilterExpression: { status: "ACTIVE" }, name: "unique_active_text" });

// Prefix search within one kind (idioms or proverbs).
db.Phrases.createIndex({ status: 1, kind: 1, text: 1 }, { name: "status_kind_text" });

// "Phrases with this word" and search on a word inside the phrase (words is an array: multikey).
db.Phrases.createIndex({ words: 1, status: 1, kind: 1 }, { name: "words_status_kind" });
