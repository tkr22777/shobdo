// What the search box looks up for a query, and which alternatives it offers.

import { soundAlikeWords } from './suggest.js';

const LATIN = /[a-z]/i;

/**
 * @param {string} query what was typed (English letters or Bengali)
 * @param {{toBangla:Function,toCandidates:Function}} parser a RidmikParser
 * @param {{model, filter}|null} phonetic loaded data, or null while it loads
 * @returns {{searchString:string, candidates:string[], converted:boolean}}
 *   candidates are shown only when there is more than one.
 */
export function planSearch(query, parser, phonetic) {
  if (!LATIN.test(query)) return { searchString: query, candidates: [], converted: false };

  const typed = parser.toBangla(query);
  const words = phonetic && !LATIN.test(typed) ? soundAlikeWords(typed, phonetic) : [];
  if (words.length) {
    // Keep what was typed as the last choice, so it can always be picked.
    const candidates = words.includes(typed) ? words : [...words, typed];
    return { searchString: words[0], candidates: candidates.length > 1 ? candidates : [], converted: true };
  }

  // No data yet, or nothing matched: the consonant swaps Ridmik offers.
  const all = parser.toCandidates(query);
  return { searchString: all[0] || typed, candidates: all.length > 1 ? all : [], converted: true };
}
