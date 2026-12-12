import { useEffect, useState, useRef, useCallback } from 'react';
import { useLikes } from '../context/LikeContext';
import LikeButton from './LikeButton';
import { readableUrl } from '../lib/shareUrl';
import PhraseDetail from './PhraseDetail';
import WordPhrases from './WordPhrases';
import LikedWordsPage from './LikedWordsPage';
import SettingsPage from './SettingsPage';

function getBengaliDigit(n) {
  const zero = '০'.charCodeAt(0);
  return n.toString().split('').map(d => String.fromCharCode(zero + parseInt(d))).join('');
}

function highlightWord(sentence, word, onWordClick) {
  if (!sentence) return null;
  const parts = sentence.split(/(\s+|[।,!?])/g);
  return parts.map((part, i) => {
    if (word && part.includes(word)) {
      return (
        <span key={i} className="highlighted-word" onClick={() => onWordClick(part.trim())}>
          {part}
        </span>
      );
    }
    return part;
  });
}

const ShareSVG = () => (
  <svg xmlns="http://www.w3.org/2000/svg" width="14" height="14" viewBox="0 0 24 24"
    fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round"
    strokeLinejoin="round" aria-hidden="true">
    <circle cx="18" cy="5" r="3" /><circle cx="6" cy="12" r="3" /><circle cx="18" cy="19" r="3" />
    <line x1="8.59" y1="13.51" x2="15.42" y2="17.49" />
    <line x1="15.41" y1="6.51" x2="8.59" y2="10.49" />
  </svg>
);

const CheckSVG = () => (
  <svg xmlns="http://www.w3.org/2000/svg" width="14" height="14" viewBox="0 0 24 24"
    fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round"
    strokeLinejoin="round" aria-hidden="true">
    <polyline points="20 6 9 17 4 12" />
  </svg>
);

function EmptyState({ label = 'একটি শব্দ খুঁজুন', hint = 'Type a word to begin' }) {
  return (
    <div className="empty-state">
      <div className="empty-ornament">শ</div>
      <p>{label}<br />
        <span style={{ opacity: 0.6, fontSize: '0.85em' }}>{hint}</span>
      </p>
    </div>
  );
}

export default function WordDetail({ data, viewMode, onTagClick, onOpenWord, onShowLiked, phrase, onOpenPhrase }) {
  const { fetchLikeCount } = useLikes();
  const [shareCopied, setShareCopied] = useState(false);
  const articleRef = useRef(null);

  useEffect(() => {
    if (data?.id) {
      fetchLikeCount(data.id);
    }
    // Scroll to top when a new word is loaded
    if (articleRef.current) {
      articleRef.current.scrollTop = 0;
    }
  }, [data?.id]);

  // A page that opens (settings, liked words, a phrase) starts at its top
  useEffect(() => {
    if (articleRef.current) {
      articleRef.current.scrollTop = 0;
    }
  }, [viewMode, phrase?.id]);

  const handleShare = () => {
    if (!data?.spelling) return;
    const url = new URL(window.location.origin);
    url.pathname = `/bn/word/${encodeURIComponent(data.spelling)}`;
    navigator.clipboard.writeText(readableUrl(url)).catch(() => {});
    setShareCopied(true);
    setTimeout(() => setShareCopied(false), 2000);
  };

  let content;
  if (viewMode === 'settings') {
    content = <SettingsPage onShowLiked={onShowLiked} />;
  } else if (viewMode === 'liked') {
    content = <LikedWordsPage onOpenWord={onOpenWord} />;
  } else if (viewMode === 'idioms' || viewMode === 'proverbs') {
    content = phrase
      ? <PhraseDetail phrase={phrase} onWordClick={onTagClick} />
      : viewMode === 'idioms'
        ? <EmptyState label="একটি বাগধারা খুঁজুন" hint="BETA · Type an idiom to begin" />
        : <EmptyState label="একটি প্রবাদ খুঁজুন" hint="BETA · Type a proverb to begin" />;
  } else if (!data) {
    content = <EmptyState />;
  } else {
    const meanings = data.meanings || {};
    const entries = Object.entries(meanings);
    const totalMeanings = entries.length;
    const firstMeaning = entries[0]?.[1];
    const deckText = firstMeaning?.text || '';

    const allSynonyms = [];
    entries.forEach(([, meaning]) => {
      if (Array.isArray(meaning.synonyms)) allSynonyms.push(...meaning.synonyms);
    });
    const uniqueSynonyms = [...new Set(allSynonyms)].slice(0, 8);

    content = (
      <div className="article">
        <h1 className="article-headline">{data.spelling}</h1>
        {deckText && <div className="article-deck">{deckText}</div>}
        <div className="article-byline" data-word-id={data.id}>
          <span>বাংলা</span>
          <div style={{ display: 'flex', gap: '8px', alignItems: 'center' }}>
            <button className="meaning-share-btn" onClick={handleShare}>
              {shareCopied ? <><CheckSVG /> কপি হয়েছে</> : <><ShareSVG /> শেয়ার</>}
            </button>
            <LikeButton key={data.id} wordId={data.id} />
          </div>
        </div>
        <div className="article-body">
          {entries.map(([key, meaning], index) => {
            const isFirst = index === 0;
            const hasSynonyms = Array.isArray(meaning.synonyms) && meaning.synonyms.length > 0;
            const hasAntonyms = Array.isArray(meaning.antonyms) && meaning.antonyms.length > 0;
            const hasExample = !!meaning.exampleSentence;

            return (
              <div key={key}>
                <p className="def-graf">
                  {totalMeanings > 1 && (
                    <span className="meaning-number">{getBengaliDigit(index + 1)}.</span>
                  )}{' '}
                  {meaning.text}
                </p>
                {meaning.partOfSpeech && (
                  <div className="pos-badge">{meaning.partOfSpeech}</div>
                )}
                {hasExample && (
                  <p className="example-graf">
                    {highlightWord(meaning.exampleSentence, data.spelling, onTagClick)}
                  </p>
                )}
                {(hasSynonyms || hasAntonyms) && (
                  <div className="syn-ant-row">
                    {hasSynonyms && (
                      <>
                        <span className="syn-ant-label">সমার্থ</span>
                        {meaning.synonyms.map(s => (
                          <span key={s} className="syn-word" onClick={() => onTagClick(s)}>{s}</span>
                        ))}
                      </>
                    )}
                    {hasSynonyms && hasAntonyms && <span className="syn-ant-sep">·</span>}
                    {hasAntonyms && (
                      <>
                        <span className="syn-ant-label">বিপরীত</span>
                        {meaning.antonyms.map(a => (
                          <span key={a} className="ant-word" onClick={() => onTagClick(a)}>{a}</span>
                        ))}
                      </>
                    )}
                  </div>
                )}
                {isFirst && totalMeanings > 1 && hasExample && (
                  <div className="pull-quote">
                    &ldquo;{meaning.exampleSentence}&rdquo;
                  </div>
                )}
              </div>
            );
          })}
        </div>
        <WordPhrases spelling={data.spelling} onOpenPhrase={onOpenPhrase} />
        {uniqueSynonyms.length > 0 && (
          <div className="article-footer">
            <div className="footer-label">সম্পর্কিত শব্দ</div>
            <div className="word-tags">
              {uniqueSynonyms.map(s => (
                <span
                  key={s}
                  className="word-tag"
                  onClick={() => onTagClick(s)}
                >
                  {s}
                </span>
              ))}
            </div>
          </div>
        )}
      </div>
    );
  }

  return (
    <article id="wordMeaning" ref={articleRef}>
      {content}
    </article>
  );
}
