// A compact "is this a dictionary word?" check. Each word becomes a number in
// [0, words × 2^bitsPerGap); the sorted numbers are stored as Rice-coded gaps
// (a Golomb-coded set). It never says no for a real word, and wrongly says yes
// for about 1 in 2^bitsPerGap other strings (0.1% at 10), in ~1.45 bytes a word.

import { cleanText } from './letters.js';

function hash32(text) {
  let h = 0x811c9dc5;
  for (let i = 0; i < text.length; i++) {
    h ^= text.charCodeAt(i);
    h = Math.imul(h, 0x01000193);
  }
  // final mix (murmur3) so similar spellings land far apart
  h ^= h >>> 16;
  h = Math.imul(h, 0x85ebca6b);
  h ^= h >>> 13;
  h = Math.imul(h, 0xc2b2ae35);
  h ^= h >>> 16;
  return h >>> 0;
}

const slot = (word, range) => hash32(cleanText(word)) % range;

/** @returns {{count:number, range:number, bitsPerGap:number, bytes:Uint8Array}} */
export function buildWordFilter(words, bitsPerGap = 10) {
  const unique = [...new Set(words.map(cleanText))];
  const range = Math.min(2 ** 32 - 1, Math.max(1, unique.length) * 2 ** bitsPerGap);
  const values = [...new Set(unique.map((w) => slot(w, range)))].sort((a, b) => a - b);

  const out = [];
  let byte = 0;
  let used = 0;
  const writeBit = (bit) => {
    byte |= bit << used;
    if (++used === 8) { out.push(byte); byte = 0; used = 0; }
  };
  let prev = 0;
  for (const v of values) {
    const gap = v - prev;
    prev = v;
    for (let q = Math.floor(gap / 2 ** bitsPerGap); q > 0; q--) writeBit(1);
    writeBit(0);
    for (let b = 0; b < bitsPerGap; b++) writeBit((gap >>> b) & 1);
  }
  if (used) out.push(byte);
  return { count: values.length, range, bitsPerGap, bytes: Uint8Array.from(out) };
}

export function createWordFilter({ count, range, bitsPerGap, bytes }) {
  const values = new Uint32Array(count);
  let pos = 0;
  const readBit = () => (bytes[pos >> 3] >> (pos++ & 7)) & 1;
  let prev = 0;
  for (let i = 0; i < count; i++) {
    let q = 0;
    while (readBit()) q++;
    let r = 0;
    for (let b = 0; b < bitsPerGap; b++) r |= readBit() << b;
    prev += q * 2 ** bitsPerGap + (r >>> 0);
    values[i] = prev;
  }

  return {
    has(word) {
      const target = slot(word, range);
      let lo = 0;
      let hi = values.length - 1;
      while (lo <= hi) {
        const mid = (lo + hi) >> 1;
        if (values[mid] === target) return true;
        if (values[mid] < target) lo = mid + 1;
        else hi = mid - 1;
      }
      return false;
    },
  };
}
