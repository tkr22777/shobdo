import { useEffect, useRef, useState } from 'react';
import { useAuth } from '../context/AuthContext';
import { getGoogleId, hasGoogleClientId, signInControlShown } from '../lib/googleIdentity';
import { hasNativeGoogleConfig, nativeGoogleIdToken } from '../lib/nativeGoogleSignIn';
import { isNativeApp } from '../lib/platform';

const GSI_POLL_MS = 250;
const GSI_MAX_POLLS = 32; // about 8 seconds

// A Google sign-in button with one line below it that says what is going on:
// loading, could not load, signing in, or failed. Used wherever a visitor can sign in.
// The website shows Google's own (GIS) button; the native app uses the plugin's account picker.
export default function GoogleSignIn() {
  return isNativeApp() ? <NativeGoogleSignIn /> : <WebGoogleSignIn />;
}

function NativeGoogleSignIn() {
  const { signIn, signInStatus, signInFailedText, clearSignInError } = useAuth();
  const [picking, setPicking] = useState(false);
  const [pickFailed, setPickFailed] = useState(false);

  useEffect(() => signInControlShown(), []);

  if (!hasNativeGoogleConfig()) {
    return <p className="sign-in-note">এই অ্যাপে Google সাইন-ইন এখনো চালু করা হয়নি।</p>;
  }

  const working = picking || signInStatus === 'working';

  const start = async () => {
    clearSignInError();
    setPickFailed(false);
    setPicking(true);
    try {
      const idToken = await nativeGoogleIdToken();
      setPicking(false);
      if (idToken) await signIn(idToken); // null: the user closed Google's dialog
    } catch {
      setPicking(false);
      setPickFailed(true);
    }
  };

  let status = null;
  if (working) {
    status = <p className="sign-in-note" role="status">সাইন ইন হচ্ছে…</p>;
  } else if (pickFailed || signInStatus === 'failed') {
    status = <p className="sign-in-note sign-in-note--error" role="alert">{signInFailedText}</p>;
  }

  return (
    <div className="google-sign-in">
      <div className="sign-in-google">
        <button type="button" className="sign-in-btn sign-in-native" onClick={start} disabled={working}>
          Google দিয়ে সাইন ইন
        </button>
      </div>
      <div className="sign-in-status">{status}</div>
    </div>
  );
}

function WebGoogleSignIn() {
  const { signInStatus, signInFailedText } = useAuth();
  const [gsiState, setGsiState] = useState('loading'); // 'loading' | 'ready' | 'failed'
  const googleBtnRef = useRef(null);

  useEffect(() => signInControlShown(), []);

  // Render Google's button, waiting for the GSI script if it has not loaded yet.
  useEffect(() => {
    if (!hasGoogleClientId) return;

    let timer;
    let polls = 0;
    const render = () => {
      const id = getGoogleId();
      if (!id) {
        polls += 1;
        if (polls > GSI_MAX_POLLS) {
          setGsiState('failed');
          return;
        }
        timer = setTimeout(render, GSI_POLL_MS);
        return;
      }
      const el = googleBtnRef.current;
      if (!el) return;
      el.replaceChildren();
      id.renderButton(el, {
        type: 'standard',
        theme: 'outline',
        size: 'large',
        text: 'continue_with',
        shape: 'pill',
        logo_alignment: 'left',
        width: '260',
      });
      setGsiState('ready');
    };

    setGsiState('loading');
    render();
    return () => clearTimeout(timer);
  }, []);

  if (!hasGoogleClientId) {
    return <p className="sign-in-note">এই সাইটে Google সাইন-ইন এখনো চালু করা হয়নি।</p>;
  }

  let status = null;
  if (gsiState === 'failed') {
    status = (
      <p className="sign-in-note" role="alert">
        Google সাইন-ইন লোড করা যায়নি। পাতাটি আবার লোড করে চেষ্টা করুন।
      </p>
    );
  } else if (signInStatus === 'working') {
    status = <p className="sign-in-note" role="status">সাইন ইন হচ্ছে…</p>;
  } else if (signInStatus === 'failed') {
    status = <p className="sign-in-note sign-in-note--error" role="alert">{signInFailedText}</p>;
  } else if (gsiState === 'loading') {
    status = <p className="sign-in-note">লোড হচ্ছে…</p>;
  }

  return (
    <div className={`google-sign-in${gsiState === 'failed' ? ' google-sign-in--failed' : ''}`}>
      {/* Google fills this element; React must not put children in it. */}
      <div ref={googleBtnRef} className="sign-in-google"></div>
      {/* Always there, so a message does not push the content below it */}
      <div className="sign-in-status">{status}</div>
    </div>
  );
}
