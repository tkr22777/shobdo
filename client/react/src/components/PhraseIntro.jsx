import { useEffect, useState } from 'react';
import { countPhrases } from '../api';
import { PHRASE_SECTIONS } from '../lib/phrases';

const toBengali = (n) => n.toLocaleString('bn-BD');

// The idioms or proverbs section before anything is chosen: how many there are and how to search.
export default function PhraseIntro({ section, onTry }) {
  const page = PHRASE_SECTIONS[section];
  const [count, setCount] = useState(null);

  useEffect(() => {
    let live = true;
    setCount(null);
    countPhrases(page.kind).then(n => live && setCount(n)).catch(() => {});
    return () => { live = false; };
  }, [page.kind]);

  const examples = section === 'idioms' ? ['মাথা', 'চাঁদ', 'kolur'] : ['যত', 'ঘরের', 'অতি'];
  return (
    <div className="article">
      <div className="article-kicker">{page.en}</div>
      <h1 className="article-headline">{page.name}</h1>
      <div className="article-deck">
        {count ? `${toBengali(count)}টি ${page.name}, অর্থ ও উদাহরণসহ।` : `${page.name}, অর্থ ও উদাহরণসহ।`}
      </div>
      <p className="def-graf">ওপরের বাক্সে বাংলায় বা ইংরেজিতে লিখুন। যেমন:</p>
      <div className="word-tags">
        {examples.map(e => (
          <button key={e} type="button" className="word-tag" onClick={() => onTry(e)}>{e}</button>
        ))}
      </div>
    </div>
  );
}
