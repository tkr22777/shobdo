import { kindName } from '../lib/phrases';
import BetaTag from './BetaTag';

const getBengaliDigit = (n) => String(n).replace(/\d/g, d => '০১২৩৪৫৬৭৮৯'[d]);

// One idiom or proverb in the article column: meanings, literal meaning, examples, its words
// (open in the dictionary) and the collections it comes from (they ask for credit).
export default function PhraseDetail({ phrase, onWordClick }) {
  const meanings = phrase.meanings || [];
  const examples = phrase.examples || [];
  const words = (phrase.words || []).filter(w => w.length > 1);
  const sources = (phrase.sources || []).map(s => s.name).filter(Boolean);

  return (
    <div className="article">
      <div className="article-kicker">{kindName(phrase.kind)} <BetaTag /></div>
      <h1 className="article-headline">{phrase.text}</h1>
      {meanings[0] && <div className="article-deck">{meanings[0].text}</div>}
      <div className="article-byline">
        <span>{getBengaliDigit(sources.length)}টি উৎস</span>
      </div>
      <div className="article-body">
        {meanings.map((m, i) => (
          <p key={i} className="def-graf">
            {meanings.length > 1 && <span className="meaning-number">{getBengaliDigit(i + 1)}.</span>}{' '}
            {m.text}
          </p>
        ))}
        {phrase.literalMeaning && <div className="pos-badge">আক্ষরিক: {phrase.literalMeaning}</div>}
        {examples.map((e, i) => <p key={i} className="example-graf">{e}</p>)}
      </div>
      {(phrase.variants || []).length > 0 && (
        <p className="phrase-variants">অন্য রূপ: {phrase.variants.join(' · ')}</p>
      )}
      {words.length > 0 && (
        <div className="article-footer">
          <div className="footer-label">{phrase.kind === 'PROVERB' ? 'এই প্রবাদের শব্দ' : 'এই বাগধারার শব্দ'}</div>
          <div className="word-tags">
            {words.map(w => (
              <button key={w} type="button" className="word-tag" onClick={() => onWordClick(w)}>{w}</button>
            ))}
          </div>
        </div>
      )}
      <p className="phrase-beta-note"><BetaTag /> বাগধারা ও প্রবাদ অংশটি পরীক্ষামূলক; অনেক এন্ট্রি এখনো যাচাই হয়নি, ভুল থাকতে পারে।</p>
      {sources.length > 0 && (
        <p className="phrase-sources">উৎস: {sources.join(', ')} (CC BY-SA ও অন্যান্য উন্মুক্ত লাইসেন্স)।</p>
      )}
    </div>
  );
}
