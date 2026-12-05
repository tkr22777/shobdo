import { useEffect, useId, useRef, useState } from 'react';
import { useAuth } from '../context/AuthContext';

const clientId = import.meta.env.VITE_GOOGLE_CLIENT_ID;
const hasRealClientId = Boolean(clientId) && clientId !== 'YOUR_GOOGLE_CLIENT_ID';

// google.accounts.id.initialize() should run once per page. Its callback goes
// through this holder so it always reaches the currently mounted AuthSlot.
const gsi = { initialized: false, onCredential: null };

// Returns google.accounts.id once the GSI script has loaded, else null.
function getGoogleId() {
  const id = window.google?.accounts?.id;
  if (!id) return null;
  if (!gsi.initialized) {
    id.initialize({
      client_id: clientId,
      callback: (response) => gsi.onCredential?.(response),
      auto_select: true,
      // Chrome shows its own in-page account dialog instead of a popup window.
      // Browsers without FedCM ignore this and keep Google's popup.
      use_fedcm_for_button: true,
    });
    gsi.initialized = true;
  }
  return id;
}

const GSI_POLL_MS = 250;
const GSI_MAX_POLLS = 32; // about 8 seconds

const UserIcon = () => (
  <svg xmlns="http://www.w3.org/2000/svg" width="14" height="14" viewBox="0 0 24 24"
    fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round"
    strokeLinejoin="round" aria-hidden="true" focusable="false">
    <circle cx="12" cy="8" r="4" />
    <path d="M4 21c0-4.4 3.6-7 8-7s8 2.6 8 7" />
  </svg>
);

export default function AuthSlot() {
  const { user, signIn, signOut } = useAuth();
  const [open, setOpen] = useState(false);
  const [gsiState, setGsiState] = useState('loading'); // 'loading' | 'ready' | 'failed'
  const [signInFailed, setSignInFailed] = useState(false);
  const wrapRef = useRef(null);
  const triggerRef = useRef(null);
  const popoverRef = useRef(null);
  const googleBtnRef = useRef(null);
  const popoverId = useId();

  // Close the popover once signed in, so it does not reopen after a later sign-out.
  useEffect(() => {
    if (user) setOpen(false);
  }, [user]);

  // Google hands the ID token to this handler; the backend exchange is in signIn().
  useEffect(() => {
    gsi.onCredential = async (response) => {
      setSignInFailed(false);
      try {
        const u = await signIn(response.credential);
        if (!u || u.error) setSignInFailed(true);
      } catch {
        setSignInFailed(true);
      }
    };
    return () => { gsi.onCredential = null; };
  }, [signIn]);

  // Render Google's own button into the open popover, waiting for the GSI script if needed.
  useEffect(() => {
    if (!open || !hasRealClientId) return;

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
  }, [open]);

  // While open: focus the popover, close on Escape and on a click outside.
  useEffect(() => {
    if (!open) return;

    popoverRef.current?.focus();

    const onKeyDown = (e) => {
      if (e.key !== 'Escape') return;
      setOpen(false);
      triggerRef.current?.focus();
    };
    const onPointerDown = (e) => {
      if (!wrapRef.current?.contains(e.target)) setOpen(false);
    };
    document.addEventListener('keydown', onKeyDown);
    document.addEventListener('pointerdown', onPointerDown);
    return () => {
      document.removeEventListener('keydown', onKeyDown);
      document.removeEventListener('pointerdown', onPointerDown);
    };
  }, [open]);

  if (user) {
    const initials = user.name
      ? user.name.split(' ').map(w => w[0]).join('').slice(0, 2).toUpperCase()
      : '?';
    const showBadge = user.role === 'ADMIN' || user.role === 'OWNER';
    return (
      <div className="auth-slot">
        <div className="avatar" title={user.name || ''}>{initials}</div>
        <span className="auth-name">{user.name || user.email || ''}</span>
        {showBadge && <span className="role-badge">{user.role}</span>}
        <button className="sign-in-btn" onClick={signOut}>সাইন আউট</button>
      </div>
    );
  }

  const toggle = () => {
    setSignInFailed(false);
    setOpen(o => !o);
  };
  const close = () => {
    setOpen(false);
    triggerRef.current?.focus();
  };

  return (
    <div className="auth-slot">
      <div className="sign-in-wrap" ref={wrapRef}>
        <button
          ref={triggerRef}
          type="button"
          className="sign-in-btn sign-in-trigger"
          aria-haspopup="dialog"
          aria-expanded={open}
          aria-controls={open ? popoverId : undefined}
          onClick={toggle}
        >
          <UserIcon />
          সাইন ইন
        </button>

        {open && (
          <div
            ref={popoverRef}
            id={popoverId}
            className="sign-in-popover"
            role="dialog"
            aria-label="সাইন ইন"
            aria-describedby={`${popoverId}-why`}
            tabIndex={-1}
          >
            <button type="button" className="sign-in-close" aria-label="বন্ধ করুন" onClick={close}>
              ×
            </button>
            <p id={`${popoverId}-why`} className="sign-in-why">
              পছন্দের শব্দ জমিয়ে রাখতে ও সংশোধনের প্রস্তাব দিতে সাইন ইন করুন।
            </p>
            {hasRealClientId ? (
              <>
                {/* Google fills this element; React must not put children in it. */}
                <div ref={googleBtnRef} className="sign-in-google"></div>
                {gsiState === 'loading' && <p className="sign-in-note">লোড হচ্ছে…</p>}
                {gsiState === 'failed' && (
                  <p className="sign-in-note" role="alert">
                    Google সাইন-ইন লোড করা যায়নি। পাতাটি আবার লোড করে চেষ্টা করুন।
                  </p>
                )}
                {signInFailed && (
                  <p className="sign-in-note sign-in-note--error" role="alert">
                    সাইন ইন করা যায়নি। আবার চেষ্টা করুন।
                  </p>
                )}
              </>
            ) : (
              <p className="sign-in-note">এই সাইটে Google সাইন-ইন এখনো চালু করা হয়নি।</p>
            )}
          </div>
        )}
      </div>
    </div>
  );
}
