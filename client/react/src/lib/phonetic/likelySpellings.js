// Turns a sound key back into the most likely written spellings (beam search
// over optionsAt, scored by the letter model).

import { optionsAt } from './spellingOptions.js';
import { END } from './letterModel.js';

/**
 * @param {string[]} key from soundKey
 * @param {{score:Function,startHistory:Function,order:number}} model
 * @returns {{text:string, score:number}[]} spellings, most likely first (score: log probability)
 */
export function likelySpellings(key, model, { limit = 40, beam = 80 } = {}) {
  const n = key.length;
  if (!n) return [];
  const keep = model.order - 1;
  const reached = Array.from({ length: n + 1 }, () => new Map());
  reached[0].set('', { score: 0, text: '', history: model.startHistory() });

  for (let i = 0; i < n; i++) {
    const states = [...reached[i].values()].sort((a, b) => b.score - a.score).slice(0, beam);
    for (const state of states) {
      for (const [used, letters] of optionsAt(key, i)) {
        let { score, history } = state;
        for (const letter of letters) {
          score += model.score(history, letter);
          history = keep ? [...history.slice(1), letter] : history;
        }
        const text = state.text + letters.join('');
        const target = reached[i + used];
        const seen = target.get(text);
        if (!seen || seen.score < score) target.set(text, { score, text, history });
      }
    }
  }

  return [...reached[n].values()]
    .map((s) => ({ text: s.text, score: s.score + model.score(s.history, END) }))
    .sort((a, b) => b.score - a.score)
    .slice(0, limit);
}
