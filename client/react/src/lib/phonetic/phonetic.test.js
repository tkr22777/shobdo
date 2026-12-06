// Run: npm test (node --test, no extra dependencies)
import { test } from 'node:test';
import assert from 'node:assert/strict';

import { cleanText, toUnits, isBengaliWord } from './letters.js';
import { soundKey } from './soundKey.js';
import { optionsAt } from './spellingOptions.js';
import { countLetterSequences, createLetterModel } from './letterModel.js';
import { likelySpellings } from './likelySpellings.js';
import { buildWordFilter, createWordFilter } from './wordFilter.js';
import { toDataFile, fromDataFile } from './dataFormat.js';
import { soundAlikeWords } from './suggest.js';
import { planSearch } from './searchPlan.js';

const key = (s) => soundKey(toUnits(s)).join('');
const written = (k, i) => optionsAt(toUnits(k), i).map(([, letters]) => letters.join(''));

// A small dictionary is enough to train a model that picks real spellings.
const WORDS = ['ঋষি', 'ঋণ', 'হৃদয়', 'কৃষি', 'বৃষ্টি', 'সৃষ্টি', 'কর্ম', 'ধর্ম', 'নদী', 'জীবন',
  'বিশেষ', 'ভাষা', 'আলো', 'চাঁদ', 'ক্ষমা', 'জ্ঞান', 'অন্য', 'সত্য', 'মৃত্যু', 'শৈশব', 'পূর্ব',
  'কষ্ট', 'দীর্ঘ', 'মানুষ', 'দেশ', 'আকাশ', 'শব্দ', 'রিক্সা', 'অন্ন'];
const phonetic = {
  model: createLetterModel(countLetterSequences(WORDS, 3)),
  filter: createWordFilter(buildWordFilter(WORDS, 12)),
};
const fakeParser = (out, swaps = [out]) => ({ toBangla: () => out, toCandidates: () => swaps });

test('letters: a nukta stays with its letter, joiners and spacing are removed', () => {
  assert.deepEqual(toUnits('বড়'), ['ব', 'ড়']);
  assert.equal(cleanText(' ক‌া '), 'কা');
  assert.ok(isBengaliWord('ঋষি'));
  assert.ok(!isBengaliWord('ঋষি মুনি'));
  assert.ok(!isBengaliWord('rishi'));
});

test('sound key: spellings that sound alike share a key', () => {
  assert.equal(key('রিশি'), key('ঋষি'));
  assert.equal(key('হ্রিদয়'), key('হৃদয়'));
  assert.equal(key('নদি'), key('নদী'));
  assert.equal(key('করম'), key('কর্ম'));
  assert.equal(key('আল'), key('আলো'));
  assert.equal(key('বইশাখ'), key('বৈশাখ'));
  assert.equal(key('বর'), key('বড়'));
});

test('sound key: different sounds keep different keys', () => {
  assert.notEqual(key('কাল'), key('খাল'));
  assert.notEqual(key('বাঘ'), key('বাগ'));
  assert.notEqual(key('পাতা'), key('পাথা'));
});

test('options: each sound offers the letters it can be written with', () => {
  assert.deepEqual(new Set(written('ি', 0)), new Set(['ি', 'ী']));
  assert.ok(written('রিস', 0).includes('ঋ'), 'রি at the start can be ঋ');
  assert.ok(written('করিস', 1).includes('ৃ'), 'রি after a consonant can be ৃ');
  assert.ok(written('কম', 0).includes('ক্'), 'a consonant before a consonant can be joined');
  assert.ok(written('আল', 1).includes('লো'), 'the o a typist leaves out');
  assert.ok(written('খমা', 0).includes('ক্ষ'));
  assert.ok(written('গজান', 0).includes('জ্ঞ'));
  assert.ok(written('অনন', 2).includes('য'), 'a doubled sound can be য-ফলা');
  assert.ok(written('চাদ', 1).includes('াঁ'));
});

test('letter model: a likely letter scores higher than an unlikely one', () => {
  const model = createLetterModel(countLetterSequences(['কাক', 'কাল', 'কাজ'], 2));
  assert.ok(model.score(['ক'], 'া') > model.score(['ক'], 'ি'));
});

test('letter model: rare long sequences are left out when asked', () => {
  const all = countLetterSequences(['কাক', 'কাক', 'বিল'], 3, 1);
  const pruned = countLetterSequences(['কাক', 'কাক', 'বিল'], 3, 2);
  assert.ok(all.ngrams['ব|ি|ল']);
  assert.equal(pruned.ngrams['ব|ি|ল'], undefined);
  assert.ok(pruned.ngrams['ক|া|ক']);
  assert.ok(pruned.ngrams['ল'], 'shorter sequences are always kept');
});

test('likely spellings: the real word is among the first for its key', () => {
  for (const word of ['ঋষি', 'হৃদয়', 'কর্ম', 'নদী', 'বৃষ্টি', 'জীবন']) {
    const got = likelySpellings(soundKey(toUnits(word)), phonetic.model, { limit: 10 }).map((s) => s.text);
    assert.ok(got.includes(word), `${word} not in ${got.join(' ')}`);
  }
});

test('word filter: every word is found, most non-words are not', () => {
  const words = Array.from({ length: 2000 }, (_, i) => 'শব্দ' + i);
  const filter = createWordFilter(buildWordFilter(words, 10));
  assert.ok(words.every((w) => filter.has(w)));
  const wrong = Array.from({ length: 20000 }, (_, i) => 'অন্য' + i).filter((w) => filter.has(w));
  assert.ok(wrong.length < 60, `${wrong.length} false positives`); // expected ~20
});

test('data file: survives a round trip', () => {
  const counts = countLetterSequences(WORDS, 3);
  const filter = buildWordFilter(WORDS, 10);
  const data = JSON.parse(JSON.stringify(toDataFile(counts, filter, WORDS.length)));
  const back = fromDataFile(data);
  assert.ok(WORDS.every((w) => back.filter.has(w)));
  assert.equal(back.model.score(['^', '^'], 'ঋ'), phonetic.model.score(['^', '^'], 'ঋ'));
  assert.throws(() => fromDataFile({ ...data, version: 99 }));
});

test('sound-alike words: Ridmik output finds the real word', () => {
  assert.equal(soundAlikeWords('রিশি', phonetic)[0], 'ঋষি');
  assert.equal(soundAlikeWords('হ্রিদয়', phonetic)[0], 'হৃদয়');
  assert.equal(soundAlikeWords('করম', phonetic)[0], 'কর্ম');
  assert.equal(soundAlikeWords('খমা', phonetic)[0], 'ক্ষমা');
  assert.equal(soundAlikeWords('গ্যান', phonetic)[0], 'জ্ঞান');
  assert.ok(soundAlikeWords('অন্ন', phonetic).includes('অন্য'));
});

test('sound-alike words: an exact word stays first, only real words are offered', () => {
  const got = soundAlikeWords('অন্ন', phonetic);
  assert.equal(got[0], 'অন্ন');
  assert.ok(got.every((w) => WORDS.includes(w)));
});

test('sound-alike words: nothing for empty, non-Bengali or phrase input', () => {
  assert.deepEqual(soundAlikeWords('', phonetic), []);
  assert.deepEqual(soundAlikeWords('রিশি abc', phonetic), []);
  assert.deepEqual(soundAlikeWords('ঋষি মুনি', phonetic), []);
});

test('search plan: Bengali input is searched as typed', () => {
  assert.deepEqual(planSearch('ঋষি', fakeParser('x'), phonetic), { searchString: 'ঋষি', candidates: [], converted: false });
});

test('search plan: searches the best real word and keeps what was typed as a choice', () => {
  const plan = planSearch('rishi', fakeParser('রিশি'), phonetic);
  assert.equal(plan.searchString, 'ঋষি');
  assert.equal(plan.candidates.at(-1), 'রিশি');
  assert.ok(plan.converted);
});

test('search plan: without data, or with no real word, Ridmik swaps are used as before', () => {
  const swaps = ['কখগ', 'কখঘ'];
  assert.deepEqual(planSearch('kkg', fakeParser('কখগ', swaps), null).candidates, swaps);
  assert.deepEqual(planSearch('kkg', fakeParser('কখগ', swaps), phonetic).candidates, swaps);
  assert.equal(planSearch('kkg', fakeParser('কখগ', swaps), phonetic).searchString, 'কখগ');
});
