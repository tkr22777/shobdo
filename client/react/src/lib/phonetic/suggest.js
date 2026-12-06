// Real dictionary words that sound like a Bengali spelling.

import { cleanText, isBengaliUnit, toUnits } from './letters.js';
import { soundKey } from './soundKey.js';
import { likelySpellings } from './likelySpellings.js';

const MAX_LETTERS = 24; // longer input: skip, the search box still works as before
// A word much less likely than the best one found is probably a false "yes" from
// the word check (log probability; 4 ≈ 55 times less likely).
const MAX_SCORE_GAP = 4;

/**
 * @param {string} spelling Bengali text, e.g. Ridmik's output for what was typed
 * @param {{model, filter}} phonetic from fromDataFile
 * @returns {string[]} words, best first. The spelling itself comes first when it
 *   is a word, so someone who types the exact spelling is never overruled.
 */
export function soundAlikeWords(spelling, { model, filter }, { max = 5 } = {}) {
  const text = cleanText(spelling);
  const units = toUnits(text);
  if (!units.length || units.length > MAX_LETTERS || !units.every(isBengaliUnit)) return [];

  const found = likelySpellings(soundKey(units), model).filter((s) => filter.has(s.text));
  const best = found.length ? found[0].score : 0;
  const words = found.filter((s) => s.score >= best - MAX_SCORE_GAP).map((s) => s.text);
  const ordered = filter.has(text) ? [text, ...words] : words;
  return [...new Set(ordered)].slice(0, max);
}
