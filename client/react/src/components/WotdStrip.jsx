import { useState, useEffect } from 'react';
import { getWordOfDay, getIdiomOfDay } from '../api';
import BetaTag from './BetaTag';

function todayKey(prefix = 'wotd') {
  const d = new Date();
  const mm = String(d.getMonth() + 1).padStart(2, '0');
  const dd = String(d.getDate()).padStart(2, '0');
  return `${prefix}_${d.getFullYear()}-${mm}-${dd}`;
}

// The day's item from this browser's cache, else from the server (then cached)
function useDaily(prefix, fetcher, isValid) {
  const [item, setItem] = useState(null);
  useEffect(() => {
    const key = todayKey(prefix);
    let cached = null;
    try { cached = JSON.parse(localStorage.getItem(key)); } catch {}
    if (isValid(cached)) {
      setItem(cached);
      return;
    }
    fetcher()
      .then(data => {
        if (!isValid(data)) return;
        setItem(data);
        try { localStorage.setItem(key, JSON.stringify(data)); } catch {}
      })
      .catch(() => {});
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);
  return item;
}

function firstMeaningText(data) {
  if (!data?.meanings) return '';
  const keys = Object.keys(data.meanings);
  return keys.length ? (data.meanings[keys[0]].text || '') : '';
}

export default function WotdStrip({ onNavigate, onOpenPhrase }) {
  const wotd = useDaily('wotd', getWordOfDay, d => !!d?.spelling);
  const idiom = useDaily('idiom', getIdiomOfDay, d => !!d?.id && !!d?.text);

  const handleWordClick = () => {
    if (wotd?.spelling) onNavigate(wotd.spelling);
  };
  const handleIdiomClick = () => {
    if (idiom) onOpenPhrase({ id: idiom.id, text: idiom.text, kind: idiom.kind, meaning: idiom.meanings?.[0]?.text || '' });
  };

  return (
    <div className="wotd-strip">
      <span className="wotd-label">আজকের শব্দ</span>
      <span className="wotd-sep">&middot;</span>
      <span className="wotd-word" onClick={handleWordClick}>
        {wotd?.spelling || ''}
      </span>
      <span className="wotd-sep">&middot;</span>
      <span className="wotd-def">{wotd ? firstMeaningText(wotd) : ''}</span>
      {idiom && (
        <span className="wotd-idiom">
          <span className="wotd-label">আজকের বাগধারা <BetaTag /></span>
          <span className="wotd-sep">&middot;</span>
          <button type="button" className="wotd-word wotd-idiom-text" onClick={handleIdiomClick}>{idiom.text}</button>
          <span className="wotd-sep">&middot;</span>
          <span className="wotd-def wotd-idiom-def">{idiom.meanings?.[0]?.text || ''}</span>
        </span>
      )}
    </div>
  );
}
