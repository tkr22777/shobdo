import { useAuth } from '../context/AuthContext';

// Says that a sign-in or sign-out happened (or failed), wherever on the site it was started.
// The element is always in the page, so screen readers announce a new message.
export default function AuthToast() {
  const { notice } = useAuth();
  return (
    <div
      className={`site-toast${notice?.error ? ' site-toast--error' : ''}`}
      role="status"
      aria-live="polite"
    >
      {notice?.text || ''}
    </div>
  );
}
