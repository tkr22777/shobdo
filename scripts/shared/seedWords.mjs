/**
 * Reads the words from the seed (data/mongodump/Dictionary.gz, a mongodump archive).
 * No external dependencies — pure Node.js.
 */

import { readFileSync } from 'fs';
import { gunzipSync } from 'zlib';
import { resolve, dirname } from 'path';
import { fileURLToPath } from 'url';

const __dirname = dirname(fileURLToPath(import.meta.url));
export const SEED_PATH = resolve(__dirname, '../../data/mongodump/Dictionary.gz');

// ---------------------------------------------------------------------------
// Minimal BSON reader — no external dependencies.
// Extracts the top-level "spelling" and "status" strings of each concatenated document.
// BSON spec: https://bsonspec.org/spec.html
// ---------------------------------------------------------------------------

/** Returns the new offset after skipping over a BSON value of the given type. */
function skipValue(buf, pos, type) {
  switch (type) {
    case 0x01: return pos + 8;                               // Double
    case 0x02: return pos + 4 + buf.readInt32LE(pos);        // String (4-byte len + data + null)
    case 0x03: case 0x04: return pos + buf.readInt32LE(pos); // Document / Array
    case 0x05: return pos + 4 + 1 + buf.readInt32LE(pos);    // Binary
    case 0x06: return pos;                                    // Undefined (deprecated)
    case 0x07: return pos + 12;                              // ObjectId
    case 0x08: return pos + 1;                               // Boolean
    case 0x09: return pos + 8;                               // UTC datetime
    case 0x0a: return pos;                                    // Null
    case 0x0b: {                                              // Regex (two null-terminated strings)
      while (buf[pos] !== 0) pos++; pos++;
      while (buf[pos] !== 0) pos++; pos++;
      return pos;
    }
    case 0x0c: return pos + 4 + buf.readInt32LE(pos) + 12;  // DBPointer (deprecated)
    case 0x0d: return pos + 4 + buf.readInt32LE(pos);        // JS code
    case 0x0e: return pos + 4 + buf.readInt32LE(pos);        // Symbol (deprecated)
    case 0x0f: return pos + buf.readInt32LE(pos);            // JS code w/ scope
    case 0x10: return pos + 4;                               // Int32
    case 0x11: return pos + 8;                               // Timestamp
    case 0x12: return pos + 8;                               // Int64
    case 0x13: return pos + 16;                              // Decimal128
    case 0x7f: case 0xff: return pos;                        // MaxKey / MinKey
    default:
      throw new Error(`Unknown BSON type 0x${type.toString(16)} at buffer offset ${pos - 1}`);
  }
}

function extractWords(buf, startOffset = 0) {
  const words = [];
  let offset = startOffset;

  while (offset + 4 <= buf.length) {
    // Skip 0xFFFFFFFF terminators used in mongodump archive format
    if (buf.readUInt32LE(offset) === 0xFFFFFFFF) { offset += 4; continue; }

    const docSize = buf.readInt32LE(offset);
    if (docSize < 5 || offset + docSize > buf.length) break;

    const docEnd = offset + docSize - 1; // exclude terminal 0x00
    let pos = offset + 4;               // skip 4-byte size field
    let spelling = null;
    let status = null;

    while (pos < docEnd && (spelling === null || status === null)) {
      const type = buf[pos++];
      if (type === 0x00) break; // document terminator

      // Read null-terminated key
      const keyStart = pos;
      while (pos < docEnd && buf[pos] !== 0) pos++;
      const key = buf.slice(keyStart, pos).toString('utf8');
      pos++; // skip null terminator

      if (type === 0x02 && (key === 'spelling' || key === 'status')) {
        const strLen = buf.readInt32LE(pos);
        const value  = buf.slice(pos + 4, pos + 4 + strLen - 1).toString('utf8');
        if (key === 'spelling') spelling = value; else status = value;
      }
      pos = skipValue(buf, pos, type);
    }

    if (spelling !== null) words.push({ spelling, status });
    offset += docSize;
  }

  return words;
}

/** Every word document in the seed: [{ spelling, status }]. */
export function readSeedWords(archivePath = SEED_PATH) {
  const buf = gunzipSync(readFileSync(archivePath));
  return extractWords(buf, 4); // offset 4 skips the 4-byte magic
}

/** Spellings of the words that are not deleted. */
export function readActiveSpellings(archivePath = SEED_PATH) {
  return readSeedWords(archivePath).filter((w) => w.status !== 'DELETED').map((w) => w.spelling);
}
