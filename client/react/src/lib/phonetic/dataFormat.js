// The data file shipped to the browser: the letter model's counts and the word
// filter, with the filter's bytes in base64. Written by
// scripts/generate-phonetic-data.mjs, read by loadPhoneticData.

import { createLetterModel } from './letterModel.js';
import { createWordFilter } from './wordFilter.js';

export const FORMAT_VERSION = 2;

function bytesToBase64(bytes) {
  let binary = '';
  for (let i = 0; i < bytes.length; i += 0x8000) {
    binary += String.fromCharCode(...bytes.subarray(i, i + 0x8000));
  }
  return btoa(binary);
}

function base64ToBytes(text) {
  const binary = atob(text);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  return bytes;
}

/** @param letterCounts from countLetterSequences @param filter from buildWordFilter */
export function toDataFile(letterCounts, filter, wordCount) {
  return {
    version: FORMAT_VERSION,
    words: wordCount,
    letters: letterCounts,
    filter: { count: filter.count, range: filter.range, bitsPerGap: filter.bitsPerGap, base64: bytesToBase64(filter.bytes) },
  };
}

/** @returns {{model, filter}} ready to use, or throws on an unknown format. */
export function fromDataFile(data) {
  if (!data || data.version !== FORMAT_VERSION) throw new Error('Unknown phonetic data format');
  return {
    model: createLetterModel(data.letters),
    filter: createWordFilter({ ...data.filter, bytes: base64ToBytes(data.filter.base64) }),
  };
}
