// The ways each position of a sound key can be written. Every option is
// [key letters it uses, letters it writes]. The letter model picks among them.

import { HASANTA, isConsonant, isVowelSign } from './letters.js';
import { membersOf } from './soundKey.js';

export function optionsAt(key, i) {
  const x = key[i];
  const prev = key[i - 1];
  const next = key[i + 1];
  const options = [];

  if (isConsonant(x)) {
    for (const letter of membersOf(x)) {
      options.push([1, [letter]]);
      if (isConsonant(next)) options.push([1, [letter, HASANTA]]); // joined letter: করম → কর্ম
      if (!isVowelSign(next)) options.push([1, [letter, 'ো']]); // the o a typist leaves out: আল → আলো
    }
    if (x === 'র' && next === 'ি') options.push([2, [isConsonant(prev) ? 'ৃ' : 'ঋ']]);
    if (x === 'খ') options.push([1, ['ক', HASANTA, 'ষ']]); // খমা → ক্ষমা
    if (x === 'গ' && next === 'জ') options.push([2, ['জ', HASANTA, 'ঞ']]); // গ্যান → জ্ঞান
    if (x === prev) options.push([1, ['য']]); // a doubled sound is often য-ফলা: অন্ন → অন্য
  } else if (x === 'অ') {
    options.push([1, ['অ']], [1, ['ও']]);
    if (next === 'ই') options.push([2, ['ঐ']]);
    if (next === 'উ') options.push([2, ['ঔ']]);
  } else if (x === 'ং') {
    options.push([1, ['ং']], [1, ['ঙ']]);
    if (isConsonant(next)) options.push([1, ['ঙ', HASANTA]]);
  } else if (x === 'া') {
    options.push([1, ['া']], [1, ['া', 'ঁ']]); // ছাদ → চাঁদ
  } else {
    for (const letter of membersOf(x)) options.push([1, [letter]]);
  }

  if (x === 'ই' && isConsonant(prev)) options.push([1, ['ৈ']]);
  if (x === 'উ' && isConsonant(prev)) options.push([1, ['ৌ']]);
  return options;
}
