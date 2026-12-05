import { useEffect, useRef, useState } from 'react';
import { useAuth } from '../context/AuthContext';
import { useLikes } from '../context/LikeContext';

import { toBengaliDigits } from '../lib/bengali';
import HeartIcon from './HeartIcon';

const NOTICE_MS = 3500;
const LONG_NOTICE_MS = 7000; // for the message about the limit, which is longer

const MESSAGES = {
  signIn: 'পছন্দ করতে সাইন ইন করুন',
  auth: 'সেশন শেষ হয়েছে, আবার সাইন ইন করুন',
  gone: 'শব্দটি আর অভিধানে নেই',
  error: 'সংরক্ষণ করা যায়নি, আবার চেষ্টা করুন',
};

const limitMessage = (limit) =>
  `পছন্দের সীমা (${toBengaliDigits(limit)}টি শব্দ) পূর্ণ হয়েছে। একটি সরালে জায়গা হবে।`;

export default function LikeButton({ wordId }) {
  const { user } = useAuth();
  const { liked, likeCounts, likeLimit, setLike } = useLikes();
  const [notice, setNotice] = useState('');
  const [busy, setBusy] = useState(false);
  const noticeTimer = useRef(null);

  useEffect(() => () => clearTimeout(noticeTimer.current), []);

  const isLiked = liked.has(wordId);
  const count = likeCounts.get(wordId) || 0;

  // A short message next to the button that goes away by itself.
  const showNotice = (text, ms = NOTICE_MS) => {
    clearTimeout(noticeTimer.current);
    setNotice(text);
    if (text) noticeTimer.current = setTimeout(() => setNotice(''), ms);
  };

  const handleClick = async (e) => {
    e.stopPropagation();
    if (!user) {
      showNotice(MESSAGES.signIn);
      return;
    }
    if (busy) return;
    setBusy(true);
    const result = await setLike(wordId, !isLiked);
    setBusy(false);
    if (result === 'busy') return;
    // At the limit nothing was stored, so the heart stays empty; the message says why
    if (result === 'limit') showNotice(limitMessage(likeLimit), LONG_NOTICE_MS);
    else showNotice(MESSAGES[result] || '');
  };

  const label = user ? (isLiked ? 'পছন্দ থেকে সরান' : 'পছন্দ করুন') : MESSAGES.signIn;

  return (
    <span className="like-wrap">
      <button
        type="button"
        className={`like-btn${isLiked ? ' liked' : ''}`}
        data-word-id={wordId}
        onClick={handleClick}
        title={label}
        aria-label={label}
        aria-busy={busy}
      >
        <HeartIcon filled={isLiked} />
      </button>
      {count > 0 && (
        <span className="like-count" data-word-id={wordId}>{count}</span>
      )}
      <span className="like-notice" role="status">{notice}</span>
    </span>
  );
}
