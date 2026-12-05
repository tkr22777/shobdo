import { useEffect, useRef, useState } from 'react';
import { useAuth } from '../context/AuthContext';
import { useLikes } from '../context/LikeContext';

const NOTICE_MS = 3500;

const MESSAGES = {
  signIn: 'পছন্দ করতে সাইন ইন করুন',
  auth: 'সেশন শেষ হয়েছে, আবার সাইন ইন করুন',
  error: 'সংরক্ষণ করা যায়নি, আবার চেষ্টা করুন',
};

export default function LikeButton({ wordId }) {
  const { user } = useAuth();
  const { liked, likeCounts, setLike } = useLikes();
  const [notice, setNotice] = useState('');
  const [busy, setBusy] = useState(false);
  const noticeTimer = useRef(null);

  useEffect(() => () => clearTimeout(noticeTimer.current), []);

  const isLiked = liked.has(wordId);
  const count = likeCounts.get(wordId) || 0;

  // A short message next to the button that goes away by itself.
  const showNotice = (text) => {
    clearTimeout(noticeTimer.current);
    setNotice(text);
    if (text) noticeTimer.current = setTimeout(() => setNotice(''), NOTICE_MS);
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
    if (result !== 'busy') showNotice(MESSAGES[result] || '');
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
        {isLiked ? '♥' : '♡'}
      </button>
      {count > 0 && (
        <span className="like-count" data-word-id={wordId}>{count}</span>
      )}
      <span className="like-notice" role="status">{notice}</span>
    </span>
  );
}
