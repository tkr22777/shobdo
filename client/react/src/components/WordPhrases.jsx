import { useEffect, useState } from 'react';
import { phrasesWithWord } from '../api';
import { kindName } from '../lib/phrases';
import BetaTag from './BetaTag';

const SHOWN = 5;
const toBengali = (n) => n.toLocaleString('bn-BD');

// On a word's page: the idioms and proverbs that contain the word. Nothing shows if there are none.
export default function WordPhrases({ spelling, onOpenPhrase }) {
  const [phrases, setPhrases] = useState([]);
  const [all, setAll] = useState(false);

  useEffect(() => {
    let live = true;
    setPhrases([]);
    setAll(false);
    phrasesWithWord(spelling).then(list => live && setPhrases(list || [])).catch(() => {});
    return () => { live = false; };
  }, [spelling]);

  if (phrases.length === 0) return null;
  const shown = all ? phrases : phrases.slice(0, SHOWN);
  return (
    <section className="phrase-block" aria-label={`‘${spelling}’ দিয়ে বাগধারা ও প্রবাদ`}>
      <div className="footer-label">‘{spelling}’ দিয়ে বাগধারা ও প্রবাদ <BetaTag /></div>
      {shown.map(p => (
        <button key={p.id} type="button" className="phrase-row" onClick={() => onOpenPhrase(p)}>
          <span className="phrase-row-text">{p.text}</span>
          <span className={`phrase-badge${p.kind === 'PROVERB' ? ' phrase-badge--proverb' : ''}`}>{kindName(p.kind)}</span>
          {p.meaning && <span className="phrase-row-meaning">{p.meaning}</span>}
        </button>
      ))}
      {!all && phrases.length > SHOWN && (
        <button type="button" className="phrase-more" onClick={() => setAll(true)}>
          সব {toBengali(phrases.length)}টি দেখুন
        </button>
      )}
    </section>
  );
}
