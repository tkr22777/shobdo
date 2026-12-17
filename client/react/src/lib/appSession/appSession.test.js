// Run: npm test (node --test, no extra dependencies)
import { test } from 'node:test';
import assert from 'node:assert/strict';

import { SESSION_KEY, readToken, saveToken, clearToken, appHeaders, shouldClearToken } from './appSession.js';

function memoryStorage() {
  const m = new Map();
  return {
    getItem: k => (m.has(k) ? m.get(k) : null),
    setItem: (k, v) => m.set(k, String(v)),
    removeItem: k => m.delete(k),
    map: m,
  };
}

test('token is saved, read and cleared under shobdo-session', () => {
  const s = memoryStorage();
  assert.equal(readToken(s), null);
  saveToken(s, 'abc');
  assert.equal(s.map.get(SESSION_KEY), 'abc');
  assert.equal(readToken(s), 'abc');
  clearToken(s);
  assert.equal(readToken(s), null);
});

test('empty token is not saved; missing or broken storage does not throw', () => {
  const s = memoryStorage();
  saveToken(s, undefined);
  assert.equal(s.map.size, 0);
  const fail = () => { throw new Error('blocked'); };
  const broken = { getItem: fail, setItem: fail, removeItem: fail };
  assert.equal(readToken(broken), null);
  saveToken(broken, 't');
  clearToken(broken);
  assert.equal(readToken(undefined), null);
});

test('app headers keep the given ones and add the client marker and token', () => {
  assert.deepEqual(appHeaders({ 'Content-Type': 'application/json' }, 'tok'), {
    'Content-Type': 'application/json', 'X-Shobdo-Client': 'app', 'X-Shobdo-Session': 'tok',
  });
  assert.deepEqual(appHeaders(undefined, null), { 'X-Shobdo-Client': 'app' });
});

test('token is cleared after logout and on 401/403 from /auth/me only', () => {
  assert.equal(shouldClearToken('/api/v1/auth/logout', 200), true);
  assert.equal(shouldClearToken('/api/v1/auth/logout', 500), true);
  assert.equal(shouldClearToken('/api/v1/auth/me', 401), true);
  assert.equal(shouldClearToken('/api/v1/auth/me', 403), true);
  assert.equal(shouldClearToken('/api/v1/auth/me', 500), false);
  assert.equal(shouldClearToken('/api/v1/likes', 401), false);
});
