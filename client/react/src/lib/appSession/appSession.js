// The app's session token (the website uses the session cookie instead). Pure: storage is injected.
export const SESSION_KEY = 'shobdo-session';

export function readToken(storage) {
  try { return storage?.getItem(SESSION_KEY) || null; } catch { return null; }
}

export function saveToken(storage, token) {
  if (!token) return;
  try { storage?.setItem(SESSION_KEY, token); } catch {}
}

export function clearToken(storage) {
  try { storage?.removeItem(SESSION_KEY); } catch {}
}

// Headers for an app request: the given ones plus the client marker and, when signed in, the token.
export function appHeaders(headers, token) {
  const out = { ...(headers || {}), 'X-Shobdo-Client': 'app' };
  if (token) out['X-Shobdo-Session'] = token;
  return out;
}

// After a logout, or when /auth/me says the session is gone, the stored token is dropped.
export function shouldClearToken(path, status) {
  if (path === '/api/v1/auth/logout') return true;
  return path === '/api/v1/auth/me' && (status === 401 || status === 403);
}
