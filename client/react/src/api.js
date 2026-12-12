// All API calls — no jQuery, pure fetch()

export async function searchWords(searchString) {
  const res = await fetch('/api/v1/words/search', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ searchString }),
  });
  if (!res.ok) throw new Error('Search failed');
  return res.json();
}

export async function getWordDetail(spelling) {
  // GET /api/v1/bn/word/:spelling
  const res = await fetch('/api/v1/bn/word/' + encodeURIComponent(spelling));
  if (!res.ok) throw new Error('Word detail failed');
  return res.json();
}

// ---- Idioms and proverbs (phrases). kind: 'IDIOM' | 'PROVERB' | undefined for both ----

// [{id, text, kind, meaning}] whose text, or one of whose words, starts with the query; best first
export async function searchPhrases(query, kind) {
  const res = await fetch('/api/v1/phrases/search', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ query, kind }),
  });
  if (!res.ok) throw new Error('Phrase search failed');
  return res.json();
}

// The same list for the phrases that contain this word
export async function phrasesWithWord(word) {
  const res = await fetch('/api/v1/phrases/with-word', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ word }),
  });
  if (!res.ok) throw new Error('Phrases with word failed');
  return res.json();
}

// The whole phrase: meanings, literalMeaning, examples, variants, words, sources
export async function getPhrase(id) {
  const res = await fetch('/api/v1/phrases/' + encodeURIComponent(id));
  if (!res.ok) throw new Error('Phrase failed');
  return res.json();
}

// The idiom of the day (whole phrase), the same for everyone on a UTC date
export async function getIdiomOfDay() {
  const res = await fetch('/api/v1/phrases/daily?kind=IDIOM');
  if (!res.ok) throw new Error('Idiom of the day failed');
  return res.json();
}

export async function getWordOfDay() {
  const res = await fetch('/api/v1/words/daily');
  if (!res.ok) throw new Error('Word of the day failed');
  return res.json();
}

export async function getRandomWord() {
  const res = await fetch('/api/v1/words/random');
  if (!res.ok) throw new Error('Random word failed');
  return res.json();
}

export async function getMe() {
  const res = await fetch('/api/v1/auth/me');
  if (!res.ok) return null;
  return res.json();
}

export async function signInWithGoogle(idToken) {
  const res = await fetch('/api/v1/auth/google', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ idToken }),
  });
  if (!res.ok) throw new Error('Sign-in failed');
  return res.json();
}

export async function signOut() {
  const res = await fetch('/api/v1/auth/logout', { method: 'POST' });
  if (!res.ok) throw new Error('Sign-out failed');
}

// The like calls below throw on any failed response. The error carries the HTTP status
// (401: not signed in, or the session is no longer valid) and, when the server gave them,
// its "code" (LIKE_LIMIT_REACHED, WORD_NOT_FOUND) and the "limit" of likes per user.
async function likeRequestFailed(res) {
  const err = new Error('Like request failed');
  err.status = res.status;
  const body = await res.json().catch(() => null);
  if (body && typeof body === 'object') {
    err.code = body.code;
    err.limit = body.limit;
  }
  return err;
}

// Ids of the words the signed-in user likes.
export async function getLiked() {
  const res = await fetch('/api/v1/likes');
  if (!res.ok) throw await likeRequestFailed(res);
  return res.json();
}

// The liked-words page: { limit, count, words: [{ id, spelling, meaning, partOfSpeech }] },
// newest like first.
export async function getLikedWords() {
  const res = await fetch('/api/v1/likes/words');
  if (!res.ok) throw await likeRequestFailed(res);
  return res.json();
}

// Idempotent on the server: liking an already liked word leaves it liked.
export async function likeWord(wordId) {
  const res = await fetch('/api/v1/likes', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ wordId }),
  });
  if (!res.ok) throw await likeRequestFailed(res);
  return res.json();
}

export async function unlikeWord(wordId) {
  const res = await fetch('/api/v1/likes/' + encodeURIComponent(wordId), {
    method: 'DELETE',
  });
  if (!res.ok) throw await likeRequestFailed(res);
}

export async function getLikeCount(wordId) {
  const res = await fetch('/api/v1/likes/count/' + encodeURIComponent(wordId));
  if (!res.ok) throw await likeRequestFailed(res);
  const data = await res.json();
  return data.count || 0;
}

// Suggests a new word for the dictionary; a reviewer adds it. Returns the stored request.
// Throws on any failed response. The error carries the HTTP status (401: not signed in, or the
// session is no longer valid) and, when the server gave one, its "code": WORD_EXISTS (the word
// is in the dictionary), ALREADY_SUGGESTED (it is waiting for a reviewer), INVALID_SPELLING.
export async function submitWordCreation(spelling) {
  const res = await fetch('/api/v1/requests/words', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ spelling }),
  });
  if (!res.ok) {
    const err = new Error('Submission failed');
    err.status = res.status;
    const body = await res.json().catch(() => null);
    if (body && typeof body === 'object') err.code = body.code;
    throw err;
  }
  return res.json();
}

export async function getMyRequests() {
  const res = await fetch('/api/v1/requests/mine');
  if (!res.ok) throw new Error('Failed to load submissions');
  return res.json();
}

export async function getPendingRequests() {
  const res = await fetch('/api/v1/requests');
  if (!res.ok) throw new Error('Failed to load pending requests');
  return res.json();
}

export async function approveRequest(requestId) {
  const res = await fetch('/api/v1/requests/' + encodeURIComponent(requestId) + '/approve', {
    method: 'POST',
  });
  if (!res.ok) {
    const err = await res.json().catch(() => ({}));
    throw new Error(err.error || 'Approval failed');
  }
  return res.ok;
}

export async function listUsers() {
  const res = await fetch('/api/v1/admin/users');
  if (!res.ok) throw new Error('Failed to list users');
  return res.json();
}

export async function assignRole(userId, role) {
  const res = await fetch('/api/v1/admin/users/' + encodeURIComponent(userId) + '/role', {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ role }),
  });
  if (!res.ok) throw new Error('Failed to assign role');
  return res.json();
}
