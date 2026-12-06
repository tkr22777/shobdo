// Bengali text as a list of letters ("units"): one code point each, except that a
// nukta stays with the letter before it (ড় ঢ় য় are not composed by NFC).

const NUKTA = '়';
export const HASANTA = '্';

/** NFC, without the invisible joiners that make two spellings look alike. */
export function cleanText(text) {
  return String(text).normalize('NFC').replace(/[‌‍]/g, '').trim();
}

export function toUnits(text) {
  const units = [];
  for (const ch of cleanText(text)) {
    if (ch === NUKTA && units.length) units[units.length - 1] += ch;
    else units.push(ch);
  }
  return units;
}

export const isConsonant = (u) =>
  !!u && ((u[0] >= 'ক' && u[0] <= 'হ') || u[0] === 'ৎ');

export const isVowelSign = (u) => !!u && u[0] >= 'া' && u[0] <= 'ৌ';

export const isBengaliUnit = (u) => !!u && u[0] >= 'ঀ' && u[0] <= '৿';

/** A single word made of Bengali letters only (no spaces, hyphens or digits). */
export function isBengaliWord(text) {
  return /^[ঀ-৥ৰ-৿]+$/.test(cleanText(text));
}
