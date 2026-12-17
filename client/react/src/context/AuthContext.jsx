import { createContext, useCallback, useContext, useEffect, useRef, useState } from 'react';
import { getMe, signInWithGoogle as apiSignIn, signOut as apiSignOut } from '../api';
import { isSignInControlShown, setCredentialHandler } from '../lib/googleIdentity';
import { nativeGoogleSignOut } from '../lib/nativeGoogleSignIn';
import { isNativeApp } from '../lib/platform';

const AuthContext = createContext(null);

const NOTICE_MS = 5000;

const SIGN_IN_FAILED = 'সাইন ইন করা যায়নি। একটু পরে আবার চেষ্টা করুন।';

export function AuthProvider({ children }) {
  const [user, setUser] = useState(null);
  // true until the server has said whether there is a session; until then nobody knows
  // whether the visitor is signed in, so the UI shows neither state
  const [loading, setLoading] = useState(true);
  const [signInStatus, setSignInStatus] = useState('idle'); // 'idle' | 'working' | 'failed'
  // A short message shown by AuthToast: { text, error }
  const [notice, setNotice] = useState(null);
  const noticeTimer = useRef(null);

  const showNotice = useCallback((text, error = false) => {
    clearTimeout(noticeTimer.current);
    setNotice({ text, error });
    noticeTimer.current = setTimeout(() => setNotice(null), NOTICE_MS);
  }, []);

  useEffect(() => () => clearTimeout(noticeTimer.current), []);

  useEffect(() => {
    getMe()
      .then(u => { if (u && u.id) setUser(u); })
      .catch(() => {})
      .finally(() => setLoading(false));
  }, []);

  // Exchanges Google's ID token for a session. Resolves to true when signed in.
  const signIn = useCallback(async (idToken) => {
    setSignInStatus('working');
    try {
      const u = await apiSignIn(idToken);
      if (!u || u.error || !u.id) throw new Error('Sign-in failed');
      setUser(u);
      setSignInStatus('idle');
      const name = u.name || u.email;
      showNotice(name ? `সাইন ইন হয়েছে — স্বাগতম, ${name}` : 'সাইন ইন হয়েছে');
      return true;
    } catch {
      setSignInStatus('failed');
      // Each sign-in control shows the failure itself; the notice is for when none is on the page
      if (!isSignInControlShown()) showNotice(SIGN_IN_FAILED, true);
      return false;
    }
  }, [showNotice]);

  const signOut = useCallback(async () => {
    try {
      await apiSignOut();
    } catch {
      showNotice('সাইন আউট করা যায়নি। আবার চেষ্টা করুন।', true);
      return;
    }
    if (isNativeApp()) nativeGoogleSignOut(); // never throws
    setUser(null);
    setSignInStatus('idle');
    showNotice('সাইন আউট হয়েছে');
  }, [showNotice]);

  // For when the server no longer accepts the session although the page still shows a user
  const markSignedOut = useCallback(() => setUser(null), []);

  const clearSignInError = useCallback(() => {
    setSignInStatus(status => (status === 'failed' ? 'idle' : status));
  }, []);

  // Google hands the ID token to this handler, whichever sign-in button was used
  useEffect(() => {
    setCredentialHandler((response) => { signIn(response?.credential); });
    return () => setCredentialHandler(null);
  }, [signIn]);

  return (
    <AuthContext.Provider
      value={{ user, loading, signIn, signOut, signInStatus, signInFailedText: SIGN_IN_FAILED,
        clearSignInError, markSignedOut, notice }}
    >
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth() {
  return useContext(AuthContext);
}
