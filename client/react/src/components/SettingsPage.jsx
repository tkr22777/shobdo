import { useCallback, useEffect, useState } from 'react';
import { apiFetch } from '../api';
import { useAuth } from '../context/AuthContext';
import { useLikes } from '../context/LikeContext';
import { toBengaliDigits } from '../lib/bengali';
import { initialsOf } from './AuthSlot';
import GoogleSignIn from './GoogleSignIn';
import HeartIcon from './HeartIcon';
import { serverDownMessage } from '../lib/serverDown';

const REPO_URL = 'https://github.com/tkr22777/shobdo';

// The fields of /api/v1/health shown on the page, in this order; the rest are left out.
const HEALTH_ROWS = [
  ['status', 'অবস্থা'],
  ['commit', 'সংস্করণ'],
  ['startedAt', 'সর্বশেষ আপডেট'], // the running build started then, i.e. the last deploy
];

function dayPeriod(hour) {
  if (hour < 4) return 'রাত';
  if (hour < 12) return 'সকাল';
  if (hour < 16) return 'দুপুর';
  if (hour < 18) return 'বিকেল';
  if (hour < 20) return 'সন্ধ্যা';
  return 'রাত';
}

// "৫ ডিসেম্বর ২০২৬, দুপুর ২:১৩", in the viewer's own time zone
function formatDate(value) {
  const date = new Date(value);
  if (isNaN(date)) return String(value);
  const day = new Intl.DateTimeFormat('bn-BD', { day: 'numeric', month: 'long', year: 'numeric' })
    .format(date).replace(',', '');
  const hour = date.getHours();
  const clock = `${hour % 12 || 12}:${String(date.getMinutes()).padStart(2, '0')}`;
  return `${day}, ${dayPeriod(hour)} ${toBengaliDigits(clock)}`;
}

function HealthValue({ name, value }) {
  if (name === 'commit') {
    return (
      <a href={`${REPO_URL}/commit/${value}`} target="_blank" rel="noopener noreferrer">
        {String(value).slice(0, 8)}
      </a>
    );
  }
  if (name === 'startedAt') return formatDate(value);
  return String(value);
}

function StatusCheck() {
  const [status, setStatus] = useState('loading');
  const [details, setDetails] = useState(null);
  const [error, setError]   = useState(null);

  const check = useCallback(() => {
    setStatus('loading');
    setDetails(null);
    setError(null);
    apiFetch('/api/v1/health',{ headers: { Accept: 'application/json' } })
      .then(res => {
        // While the backend restarts the proxy answers with an HTML error page, not JSON
        if (!res.ok) throw new Error('not ok');
        return res.json();
      })
      .then(data => {
        setStatus('healthy');
        if (data && typeof data === 'object') setDetails(data);
      })
      .catch(() => {
        setStatus('unhealthy');
        setError(serverDownMessage());
      });
  }, []);

  useEffect(() => { check(); }, [check]);

  const statusText =
    status === 'loading'   ? 'যাচাই করা হচ্ছে…' :
    status === 'healthy'   ? 'সচল আছে ✓' :
                             'সচল নেই';

  return (
    <div className="settings-section">
      <div className="settings-section-title">সিস্টেম</div>
      <div className="hc-status-row">
        <span className={`hc-dot ${status}`}></span>
        <span className="hc-status-text">{statusText}</span>
      </div>
      {details && (
        <div className="hc-details-table">
          <table className="hc-table">
            <tbody>
              {HEALTH_ROWS.filter(([k]) => details[k] != null).map(([k, label]) => (
                <tr key={k}><th>{label}</th><td><HealthValue name={k} value={details[k]} /></td></tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {error && <p className="hc-error">{error}</p>}
      <button className="hc-refresh-btn" onClick={check} style={{ marginTop: '12px' }}>
        পুনরায় যাচাই
      </button>
    </div>
  );
}

// Who is signed in, or how to sign in. First on the page: on phones this is the account entry.
function AccountSection({ onShowLiked }) {
  const { user, loading, signOut } = useAuth();

  let content;
  if (loading) {
    content = <p className="settings-body-text settings-muted">অ্যাকাউন্টের তথ্য দেখা হচ্ছে…</p>;
  } else if (user) {
    content = (
      <>
        <div className="settings-account-row">
          <span className="avatar avatar--static" aria-hidden="true">{initialsOf(user)}</span>
          <div className="settings-account-id">
            <span className="settings-account-name">{user.name || user.email}</span>
            {user.name && user.email && (
              <span className="settings-account-email">{user.email}</span>
            )}
          </div>
          <span className="settings-account-state">সাইন ইন করা আছে</span>
        </div>
        <div className="settings-account-actions">
          <button type="button" className="hc-refresh-btn" onClick={onShowLiked}>
            <HeartIcon filled inline /> পছন্দের শব্দ
          </button>
          <button type="button" className="settings-signout-btn" onClick={signOut}>
            সাইন আউট
          </button>
        </div>
      </>
    );
  } else {
    content = (
      <>
        <p className="settings-body-text">
          আপনি সাইন ইন করেননি। সাইন ইন করলে পছন্দের শব্দ জমিয়ে রাখতে এবং শব্দ যোগ ও
          সম্পাদনায় অবদান রাখতে পারবেন।
        </p>
        <GoogleSignIn />
      </>
    );
  }

  return (
    <div className="settings-section settings-account">
      <div className="settings-section-title">অ্যাকাউন্ট</div>
      {content}
    </div>
  );
}

export default function SettingsPage({ onShowLiked }) {
  const { likeLimit } = useLikes();

  return (
    <div className="settings-page">
      <div className="settings-header">
        <div className="article-kicker">SETTINGS</div>
        <h1 className="article-headline">সেটিংস</h1>
      </div>

      <AccountSection onShowLiked={onShowLiked} />

      {/* About */}
      <div className="settings-section">
        <div className="settings-section-title">পরিচিতি</div>
        <p className="settings-body-text">
          শব্দ একটি বাংলা অভিধান অ্যাপ্লিকেশন। এটি বাংলা শব্দের অর্থ, প্রয়োগ ও
          ব্যাকরণগত বৈশিষ্ট্য খুঁজে পেতে সাহায্য করে।
        </p>
      </div>

      {/* Likes: beta notice, shown to everyone */}
      <div className="settings-section">
        <div className="settings-section-title">
          পছন্দের শব্দ <span className="settings-beta-badge">Beta</span>
        </div>
        <p className="settings-body-text">
          শব্দ পছন্দ করার সুবিধাটি (<HeartIcon filled inline />) এখনও Beta পর্যায়ে আছে। তাই আপনার পছন্দের
          শব্দগুলোর হিসাব সবসময় ঠিকঠাক না-ও থাকতে পারে।
        </p>
        <p className="settings-body-text">
          একজন সর্বোচ্চ {toBengaliDigits(likeLimit)}টি শব্দ পছন্দে রাখতে পারেন। সীমা পূর্ণ
          হলে একটি শব্দ সরালে নতুন শব্দের জায়গা হবে।
        </p>
      </div>

      {/* Status */}
      <StatusCheck />
    </div>
  );
}
