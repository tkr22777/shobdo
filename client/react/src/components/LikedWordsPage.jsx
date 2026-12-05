import { useCallback, useEffect, useState } from 'react';
import { getLikedWords } from '../api';
import { useAuth } from '../context/AuthContext';
import { useLikes } from '../context/LikeContext';
import { toBengaliDigits } from '../lib/bengali';
import GoogleSignIn from './GoogleSignIn';
import HeartIcon from './HeartIcon';
import LikeButton from './LikeButton';

function Skeleton() {
  return (
    <div className="liked-skeleton" role="status">
      <span className="sr-only">পছন্দের শব্দ আনা হচ্ছে…</span>
      {[0, 1, 2, 3].map(i => (
        <div key={i} className="liked-skeleton-row" aria-hidden="true">
          <span className="liked-skeleton-bar liked-skeleton-bar--word"></span>
          <span className="liked-skeleton-bar"></span>
        </div>
      ))}
    </div>
  );
}

// The words the signed-in user likes, newest first. A word unliked here stays in the list
// (dimmed, heart empty) until the page is left, so one more click on the heart brings it back.
export default function LikedWordsPage({ onOpenWord }) {
  const { user, loading: authLoading, markSignedOut } = useAuth();
  const { liked, likeLimit, mergeLiked, noteLikeLimit } = useLikes();
  const [status, setStatus] = useState('loading'); // 'loading' | 'ready' | 'error'
  const [words, setWords] = useState([]);
  const [countAtLoad, setCountAtLoad] = useState(0); // likes the server counted, shown or not
  const [sessionExpired, setSessionExpired] = useState(false);
  const userId = user?.id;

  const load = useCallback(async (isCurrent = () => true) => {
    setStatus('loading');
    try {
      const page = await getLikedWords();
      if (!isCurrent()) return;
      const list = Array.isArray(page?.words) ? page.words : [];
      mergeLiked(list.map(word => word.id));
      noteLikeLimit(page?.limit);
      setWords(list);
      setCountAtLoad(Number.isInteger(page?.count) ? page.count : list.length);
      setStatus('ready');
    } catch (err) {
      if (!isCurrent()) return;
      if (err?.status === 401) {
        // The page still showed a user, but the server has no session for it any more
        setSessionExpired(true);
        markSignedOut();
        return;
      }
      setStatus('error');
    }
  }, [mergeLiked, noteLikeLimit, markSignedOut]);

  useEffect(() => {
    if (!userId) return;
    let current = true;
    setSessionExpired(false);
    load(() => current);
    return () => { current = false; };
  }, [userId, load]);

  const waiting = authLoading || (user && status === 'loading');
  const ready = !waiting && user && status === 'ready';
  const removed = words.filter(word => !liked.has(word.id)).length;
  const count = Math.max(0, countAtLoad - removed);

  let body;
  if (waiting) {
    body = <Skeleton />;
  } else if (!user) {
    body = (
      <div className="liked-state">
        <p className="liked-state-title">
          {sessionExpired
            ? 'সেশন শেষ হয়ে গেছে। আবার সাইন ইন করুন।'
            : 'পছন্দের শব্দ দেখতে সাইন ইন করুন।'}
        </p>
        <p className="liked-state-hint">
          সাইন ইন করে যেকোনো শব্দের পাশের <HeartIcon inline /> চিহ্নে চাপ দিলে শব্দটি এখানে জমা থাকবে।
        </p>
        <GoogleSignIn />
      </div>
    );
  } else if (status === 'error') {
    body = (
      <div className="liked-state" role="alert">
        <p className="liked-state-title">পছন্দের শব্দগুলো আনা যায়নি।</p>
        <p className="liked-state-hint">ইন্টারনেট সংযোগ দেখে নিয়ে আবার চেষ্টা করুন।</p>
        <button type="button" className="hc-refresh-btn" onClick={() => load()}>
          আবার চেষ্টা করুন
        </button>
      </div>
    );
  } else if (words.length === 0) {
    body = (
      <div className="liked-state">
        <p className="liked-state-title">এখনও কোনো পছন্দের শব্দ নেই</p>
        <p className="liked-state-hint">
          যেকোনো শব্দের পাশের <HeartIcon inline /> চিহ্নে চাপ দিলে শব্দটি এখানে জমা থাকবে।
        </p>
      </div>
    );
  } else {
    body = (
      <ul className="liked-list" aria-label="পছন্দের শব্দের তালিকা">
        {words.map(word => {
          const isLiked = liked.has(word.id);
          return (
            <li key={word.id} className={`liked-row${isLiked ? '' : ' liked-row--removed'}`}>
              <button
                type="button"
                className="liked-open"
                title={`${word.spelling} — শব্দটি খুলুন`}
                onClick={() => onOpenWord(word.spelling)}
              >
                <span className="liked-line">
                  <span className="liked-spelling">{word.spelling}</span>
                  {word.partOfSpeech && <span className="liked-pos">{word.partOfSpeech}</span>}
                  {!isLiked && <span className="liked-removed-note">সরানো হয়েছে</span>}
                </span>
                <span className={`liked-meaning${word.meaning ? '' : ' liked-meaning--none'}`}>
                  {word.meaning || 'অর্থ এখনও যোগ করা হয়নি'}
                </span>
              </button>
              <LikeButton wordId={word.id} />
            </li>
          );
        })}
      </ul>
    );
  }

  return (
    <div className="liked-page">
      <div className="settings-header">
        <div className="article-kicker">
          আমার সংগ্রহ <span className="settings-beta-badge">Beta</span>
        </div>
        <h1 className="article-headline">পছন্দের শব্দ</h1>
        {/* Always one line high, so the list below does not move when the count arrives */}
        <p className="liked-count" aria-live="polite">
          {ready ? (
            <>
              <span
                className="liked-count-number"
                aria-label={`${toBengaliDigits(likeLimit)}টির মধ্যে ${toBengaliDigits(count)}টি শব্দ পছন্দ করা আছে`}
              >
                {toBengaliDigits(count)} / {toBengaliDigits(likeLimit)}
              </span>
              {' '}শব্দ
              {count >= likeLimit && <span className="liked-count-full"> · সীমা পূর্ণ</span>}
              {removed > 0 && <span> · {toBengaliDigits(removed)}টি সরানো হয়েছে</span>}
            </>
          ) : ' '}
        </p>
      </div>
      {body}
    </div>
  );
}
