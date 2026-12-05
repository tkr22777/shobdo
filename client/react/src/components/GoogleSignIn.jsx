import { useEffect, useRef, useState } from 'react';
import { useAuth } from '../context/AuthContext';
import { getGoogleId, hasGoogleClientId, signInControlShown } from '../lib/googleIdentity';

const GSI_POLL_MS = 250;
const GSI_MAX_POLLS = 32; // about 8 seconds

// Google's own sign-in button with one line below it that says what is going on:
// loading, could not load, signing in, or failed. Used wherever a visitor can sign in.
export default function GoogleSignIn() {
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
