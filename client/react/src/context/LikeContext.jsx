import { createContext, useContext, useState, useEffect, useCallback, useRef } from 'react';
import { getLiked, likeWord as apiLike, unlikeWord as apiUnlike, getLikeCount } from '../api';
import { useAuth } from './AuthContext';

const LikeContext = createContext(null);

export function LikeProvider({ children }) {
  const { user } = useAuth();
  const [liked, setLiked] = useState(new Set());
  const [likeCounts, setLikeCounts] = useState(new Map());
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

  // Likes (wantLiked: true) or unlikes a word. The heart and the count change only after the
  // server confirmed the request. Resolves to 'ok', 'busy' (a request for this word is still
  // running), 'auth' (401: the session is no longer valid) or 'error'.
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
      return err && err.status === 401 ? 'auth' : 'error';
    } finally {
      inFlight.current.delete(wordId);
    }
  }, [fetchLikeCount]);

  return (
    <LikeContext.Provider value={{ liked, likeCounts, setLike, fetchLikeCount }}>
      {children}
    </LikeContext.Provider>
  );
}

export function useLikes() {
  return useContext(LikeContext);
}
