import { useCallback, useEffect, useState } from 'react';
import { useAuth } from '../context/AuthContext';
import { useLikes } from '../context/LikeContext';
import { toBengaliDigits } from '../lib/bengali';
import { initialsOf } from './AuthSlot';
import GoogleSignIn from './GoogleSignIn';

const REPO_URL = 'https://github.com/tkr22777/shobdo';

// Labels for the fields of /api/v1/health; a field without a label shows its own name.
const HEALTH_LABELS = {
  status: 'অবস্থা',
  commit: 'সংস্করণ',
  commitDate: 'কমিটের তারিখ',
  branch: 'শাখা',
  startedAt: 'চালু হয়েছে',
};

// "৫ ডিসেম্বর, ২০২৬ এ ১০:২৩ AM (১২ মিনিট আগে)", in the viewer's own time zone
function formatDate(value) {
  const date = new Date(value);
  if (isNaN(date)) return String(value);
  const absolute = date.toLocaleString('bn-BD', { dateStyle: 'long', timeStyle: 'short' });
  return `${absolute} (${timeAgo(date)})`;
}

function timeAgo(date) {
  const relative = new Intl.RelativeTimeFormat('bn', { numeric: 'auto' });
  const minutes = Math.round((date - Date.now()) / 60000); // negative: in the past
  if (Math.abs(minutes) < 60) return relative.format(minutes, 'minute');
  const hours = Math.round(minutes / 60);
  if (Math.abs(hours) < 24) return relative.format(hours, 'hour');
  return relative.format(Math.round(hours / 24), 'day');
}

function HealthValue({ name, value }) {
  if (name === 'commit') {
    return (
      <a href={`${REPO_URL}/commit/${value}`} target="_blank" rel="noopener noreferrer">
        {String(value).slice(0, 8)}
      </a>
    );
  }
  if (name === 'commitDate' || name === 'startedAt') return formatDate(value);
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
    fetch('/api/v1/health', { headers: { Accept: 'application/json' } })
      .then(res => res.json().then(data => ({ ok: res.ok, data })))
      .then(({ ok, data }) => {
        setStatus(ok ? 'healthy' : 'unhealthy');
        if (data && typeof data === 'object') setDetails(data);
      })
      .catch(err => {
        setStatus('unhealthy');
        setError(err.message);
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
              {Object.entries(details).map(([k, v]) => (
                <tr key={k}><th>{HEALTH_LABELS[k] || k}</th><td><HealthValue name={k} value={v} /></td></tr>
              ))}
              <tr>
                <th>সোর্স কোড</th>
                <td><a href={REPO_URL} target="_blank" rel="noopener noreferrer">{REPO_URL.replace('https://', '')}</a></td>
              </tr>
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
            <span aria-hidden="true">♥</span> পছন্দের শব্দ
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
          শব্দ পছন্দ করার সুবিধাটি (♥) এখনও Beta পর্যায়ে আছে। তাই আপনার পছন্দের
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
