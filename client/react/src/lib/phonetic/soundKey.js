// The sound key of a spelling: letters that sound alike collapse to one, and the
// marks a casual typist leaves out (hasanta, the ো sign) are dropped.
// রিশি, ঋষি and রিষী all have the same key.

import { HASANTA } from './letters.js';

const RRA = 'ড়'; // ড়
const RHA = 'ঢ়'; // ঢ়

/** Each class: its key letter first, then every letter that sounds like it. */
export const SOUND_CLASSES = [
  ['স', 'শ', 'ষ'],
  ['ন', 'ণ'],
  ['জ', 'য'],
  ['ত', 'ট', 'ৎ'],
  ['থ', 'ঠ'],
  ['দ', 'ড'],
  ['ধ', 'ঢ'],
  ['র', RRA, RHA],
  ['চ', 'ছ'],
  ['ি', 'ী'],
  ['ই', 'ঈ'],
  ['ু', 'ূ'],
  ['উ', 'ঊ'],
];

const KEY_LETTER = new Map();
const MEMBERS = new Map();
for (const members of SOUND_CLASSES) {
  for (const m of members) KEY_LETTER.set(m, members[0]);
  MEMBERS.set(members[0], members);
}

/** The letters a key letter can stand for (itself when it has no class). */
export const membersOf = (keyLetter) => MEMBERS.get(keyLetter) || [keyLetter];

// Letters written as a sequence of simpler sounds.
const EXPANSIONS = {
  'ঋ': ['র', 'ি'],
  'ৃ': ['র', 'ি'],
  'ৈ': ['ই'],
  'ঐ': ['অ', 'ই'],
  'ৌ': ['উ'],
  'ঔ': ['অ', 'উ'],
};

// Kept out of the key: a casual typist rarely types them.
const DROPPED = new Set([HASANTA, 'ো']);
const MERGED = { 'ও': 'অ', 'ঙ': 'ং' };

/** @param {string[]} units letters from toUnits */
export function soundKey(units) {
  const key = [];
  for (const u of units) {
    for (const part of EXPANSIONS[u] || [u]) {
      const letter = KEY_LETTER.get(part) || part;
      if (DROPPED.has(letter)) continue;
      key.push(MERGED[letter] || letter);
    }
  }
  return key;
}
