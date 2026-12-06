// How likely a letter is after the two before it, learned from the dictionary's
// spellings (a letter n-gram table with simple back-off).

import { toUnits } from './letters.js';

export const START = '^';
export const END = '$';
const SEP = '|';
const BACK_OFF = Math.log(0.4);

/**
 * Counts letter sequences of length 1..order in the given words.
 * Sequences of full length seen fewer than minCount times are left out.
 */
export function countLetterSequences(words, order = 3, minCount = 1) {
  const counts = new Map();
  let total = 0;
  for (const word of words) {
    const u = [...Array(order - 1).fill(START), ...toUnits(word), END];
    for (let i = order - 1; i < u.length; i++) {
      total++;
      for (let n = 1; n <= order; n++) {
        const seq = u.slice(i - n + 1, i + 1).join(SEP);
        counts.set(seq, (counts.get(seq) || 0) + 1);
      }
    }
  }
  const ngrams = {};
  for (const [seq, c] of counts) {
    if (seq.split(SEP).length === order && c < minCount) continue;
    ngrams[seq] = c;
  }
  return { order, total, ngrams };
}

/** @param {{order:number,total:number,ngrams:Object<string,number>}} data */
export function createLetterModel({ order, total, ngrams }) {
  const counts = new Map(Object.entries(ngrams));
  const contextTotals = new Map();
  for (const [seq, c] of counts) {
    const parts = seq.split(SEP);
    const ctx = parts.length + SEP + parts.slice(0, -1).join(SEP);
    contextTotals.set(ctx, (contextTotals.get(ctx) || 0) + c);
  }
  const unseen = Math.log(1 / (total * 10));

  /** Log probability of `letter` after `history` (the last order-1 letters). */
  function score(history, letter) {
    let penalty = 0;
    for (let n = order; n >= 1; n--) {
      const ctx = history.slice(history.length - (n - 1));
      const c = counts.get([...ctx, letter].join(SEP));
      if (c) {
        const den = n === 1 ? total : contextTotals.get(n + SEP + ctx.join(SEP));
        return penalty + Math.log(c / den);
      }
      penalty += BACK_OFF;
    }
    return penalty + unseen;
  }

  const startHistory = () => Array(order - 1).fill(START);
  return { order, score, startHistory };
}
