import { createContext, useContext, useState, useEffect, useCallback, useRef } from 'react';
import { getLiked, likeWord as apiLike, unlikeWord as apiUnlike, getLikeCount } from '../api';
import { useAuth } from './AuthContext';

const LikeContext = createContext(null);

// Liked words one user can have. The server enforces it and tells its own number with
// every answer that is about the limit; this is what is shown until then.
const DEFAULT_LIKE_LIMIT = 200;

export function LikeProvider({ children }) {
  const { user } = useAuth();
  const [liked, setLiked] = useState(new Set());
  const [likeCounts, setLikeCounts] = useState(new Map());
  const [likeLimit, setLikeLimit] = useState(DEFAULT_LIKE_LIMIT);
  const inFlight = useRef(new Set()); // word ids with a like/unlike request still running

  useEffect(() => {
    if (user) {
      getLiked()
        .then(ids => setLiked(new Set(Array.isArray(ids) ? ids : [])))
        .catch(() => {});
    } else {
      setLiked(new Set());
    }
  }, [user]);

  // The count shown is always the last one the server gave; if it cannot be read, none is shown.
  const fetchLikeCount = useCallback(async (wordId) => {
    if (!wordId) return;
    try {
      const count = await getLikeCount(wordId);
      setLikeCounts(prev => new Map(prev).set(wordId, count));
    } catch {
      setLikeCounts(prev => {
        if (!prev.has(wordId)) return prev;
        const m = new Map(prev);
        m.delete(wordId);
        return m;
      });
    }
  }, []);

  // What the server says the limit is (the liked-words page and a refused like both carry it)
  const noteLikeLimit = useCallback((limit) => {
    if (Number.isInteger(limit) && limit > 0) setLikeLimit(limit);
  }, []);

  // Adds words the server just listed as liked, so their hearts are filled
  const mergeLiked = useCallback((wordIds) => {
    setLiked(prev => {
      const missing = wordIds.filter(id => !prev.has(id));
      return missing.length ? new Set([...prev, ...missing]) : prev;
    });
  }, []);

  // Likes (wantLiked: true) or unlikes a word. The heart and the count change only after the
  // server confirmed the request. Resolves to 'ok', 'busy' (a request for this word is still
  // running), 'auth' (401: the session is no longer valid), 'limit' (the user already has as
  // many liked words as allowed), 'gone' (the word is no longer in the dictionary) or 'error'.
  const setLike = useCallback(async (wordId, wantLiked) => {
    if (inFlight.current.has(wordId)) return 'busy';
    inFlight.current.add(wordId);
    try {
      let nowLiked = false;
      if (wantLiked) {
        const data = await apiLike(wordId);
        nowLiked = data.liked === true;
      } else {
        await apiUnlike(wordId);
      }
      setLiked(prev => {
        const s = new Set(prev);
        if (nowLiked) s.add(wordId); else s.delete(wordId);
        return s;
      });
      await fetchLikeCount(wordId);
      return 'ok';
    } catch (err) {
      if (err?.status === 401) return 'auth';
      if (err?.code === 'LIKE_LIMIT_REACHED') {
        noteLikeLimit(err.limit);
        return 'limit';
      }
      if (err?.code === 'WORD_NOT_FOUND') return 'gone';
      return 'error';
    } finally {
      inFlight.current.delete(wordId);
    }
  }, [fetchLikeCount, noteLikeLimit]);

  return (
    <LikeContext.Provider
      value={{ liked, likeCounts, likeLimit, setLike, fetchLikeCount, mergeLiked, noteLikeLimit }}
    >
      {children}
    </LikeContext.Provider>
  );
}

export function useLikes() {
  return useContext(LikeContext);
}
