import { useEffect, useId, useRef, useState } from 'react';
import { useAuth } from '../context/AuthContext';
import GoogleSignIn from './GoogleSignIn';
import HeartIcon from './HeartIcon';

const UserIcon = () => (
  <svg xmlns="http://www.w3.org/2000/svg" width="14" height="14" viewBox="0 0 24 24"
    fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round"
    strokeLinejoin="round" aria-hidden="true" focusable="false">
    <circle cx="12" cy="8" r="4" />
    <path d="M4 21c0-4.4 3.6-7 8-7s8 2.6 8 7" />
  </svg>
);

export function initialsOf(user) {
  return user?.name
    ? user.name.split(' ').map(w => w[0]).join('').slice(0, 2).toUpperCase()
    : '?';
}

// The account corner of the masthead. On phones only the avatar or the sign-in icon is shown.
export default function AuthSlot({ onShowLiked, onShowAccount }) {
  const { user, loading, signOut, clearSignInError } = useAuth();
  const [open, setOpen] = useState(false);
  const wrapRef = useRef(null);
  const triggerRef = useRef(null);
  const popoverRef = useRef(null);
  const popoverId = useId();

  // Close the popover once signed in, so it does not reopen after a later sign-out.
  useEffect(() => {
    if (user) setOpen(false);
  }, [user]);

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

  // Until the server has answered, show neither "sign in" nor a user
  if (loading) {
    return <div className="auth-slot" aria-hidden="true"></div>;
  }

  if (user) {
    const displayName = user.name || user.email || '';
    const showBadge = user.role === 'ADMIN' || user.role === 'OWNER';
    const accountLabel = displayName ? `অ্যাকাউন্ট: ${displayName}` : 'অ্যাকাউন্ট';
    return (
      <>
        <div className="auth-slot">
          <button
            type="button"
            className="avatar"
            onClick={onShowAccount}
            title={accountLabel}
            aria-label={accountLabel}
          >
            {initialsOf(user)}
          </button>
          <span className="auth-name" title={displayName}>{displayName}</span>
          {showBadge && <span className="role-badge">{user.role}</span>}
        </div>
        <div className="auth-links">
          <button type="button" className="auth-link auth-link--liked" onClick={onShowLiked}>
            <HeartIcon filled inline /> পছন্দের শব্দ
          </button>
          <span aria-hidden="true">·</span>
          <button type="button" className="auth-link" onClick={signOut}>সাইন আউট</button>
        </div>
      </>
    );
  }

  const toggle = () => {
    clearSignInError();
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
          <span className="sign-in-label">সাইন ইন</span>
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
              পছন্দের শব্দ জমিয়ে রাখতে ও নতুন শব্দের প্রস্তাব দিতে সাইন ইন করুন।
            </p>
            <GoogleSignIn />
          </div>
        )}
      </div>
    </div>
  );
}
