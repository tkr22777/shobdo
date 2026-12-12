// Idioms and proverbs: the sections of the bar and the API's kinds.
export const PHRASE_SECTIONS = {
  idioms: { kind: 'IDIOM', name: 'বাগধারা', en: 'Idioms', list: 'বাগধারা তালিকা' },
  proverbs: { kind: 'PROVERB', name: 'প্রবাদ', en: 'Proverbs', list: 'প্রবাদ তালিকা' },
};

export const isPhraseSection = (section) => section in PHRASE_SECTIONS;
export const sectionOfKind = (kind) => (kind === 'PROVERB' ? 'proverbs' : 'idioms');
export const kindName = (kind) => (kind === 'PROVERB' ? 'প্রবাদ' : 'বাগধারা');
