#!/usr/bin/env node
/**
 * Builds client/react/src/lib/phonetic/data/phoneticData.json from the seed:
 * the letter model and the word filter the search box uses to offer
 * sound-alike words (রিশি → ঋষি). Run after the seed changes and commit the file.
 *
 *   make generate-phonetic-data
 */

import { writeFileSync, mkdirSync } from 'fs';
import { resolve, dirname } from 'path';
import { fileURLToPath } from 'url';
import { readActiveSpellings } from './shared/seedWords.mjs';
import { cleanText, isBengaliWord } from '../client/react/src/lib/phonetic/letters.js';
import { countLetterSequences } from '../client/react/src/lib/phonetic/letterModel.js';
import { buildWordFilter } from '../client/react/src/lib/phonetic/wordFilter.js';
import { toDataFile } from '../client/react/src/lib/phonetic/dataFormat.js';

const __dirname = dirname(fileURLToPath(import.meta.url));
const OUT = resolve(__dirname, '../client/react/src/lib/phonetic/data/phoneticData.json');

const ORDER = 3; // a letter is judged by the two before it
const MIN_COUNT = 20; // rarer three-letter sequences are left out (38 KB instead of 69 KB, about the same accuracy)
const BITS_PER_GAP = 10; // the word check wrongly says yes for ~1 in 1,024 non-words

const words = [...new Set(readActiveSpellings().map(cleanText).filter(isBengaliWord))].sort();
const letters = countLetterSequences(words, ORDER, MIN_COUNT);
const filter = buildWordFilter(words, BITS_PER_GAP);
const json = JSON.stringify(toDataFile(letters, filter, words.length));

mkdirSync(dirname(OUT), { recursive: true });
writeFileSync(OUT, json + '\n', 'utf8');
console.log(`${words.length} single words, ${Object.keys(letters.ngrams).length} letter sequences, ` +
  `${Math.round(json.length / 1024)} KB → ${OUT}`);
