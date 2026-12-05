import { useState, useEffect } from 'react';
import { useAuth } from '../context/AuthContext';
import { submitWordCreation, getMyRequests } from '../api';
import GoogleSignIn from './GoogleSignIn';

// Requests of the kinds that could be made earlier (meanings, word edits) can still be in the list
const OP_LABEL = { CREATE: 'নতুন', UPDATE: 'সম্পাদনা', DELETE: 'মুছুন' };
const TARGET_LABEL = { WORD: 'শব্দ', MEANING: 'অর্থ' };

const LATIN_LETTER = /[A-Za-z]/;

// Which of the outcomes below a failed submission is
function outcomeOfError(err) {
  if (err?.code === 'WORD_EXISTS') return 'exists';
  if (err?.code === 'ALREADY_SUGGESTED') return 'waiting';
  if (err?.code === 'INVALID_SPELLING') return 'invalid';
  if (err?.status === 401) return 'session';
  return 'failed';
}

// What happened to the last submission, said in words, with the next step where there is one
function Outcome({ outcome, onOpenWord, onShowMine }) {
  const { kind, word } = outcome;
  const quoted = <strong className="contribute-notice-word">«{word}»</strong>;

  if (kind === 'success') {
    return (
      <div className="contribute-notice contribute-notice--ok" role="status">
        <p>{quoted} শব্দটির প্রস্তাব জমা হয়েছে। একজন পর্যালোচক যাচাই করার পর এটি অভিধানে যোগ হবে।</p>
        <button type="button" className="contribute-notice-action" onClick={onShowMine}>
          আমার জমা দেখুন
        </button>
      </div>
    );
  }
  if (kind === 'exists') {
    return (
      <div className="contribute-notice" role="status">
        <p>{quoted} শব্দটি অভিধানে আগে থেকেই আছে।</p>
        {onOpenWord && (
          <button type="button" className="contribute-notice-action" onClick={() => onOpenWord(word)}>
            শব্দটি দেখুন
          </button>
        )}
      </div>
    );
  }
  if (kind === 'waiting') {
    return (
      <div className="contribute-notice" role="status">
        <p>{quoted} শব্দটির প্রস্তাব আগেই জমা পড়েছে, এখন পর্যালোচনার অপেক্ষায় আছে। আবার জমা দিতে হবে না।</p>
      </div>
    );
  }
  if (kind === 'invalid') {
    return (
      <div className="contribute-notice contribute-notice--error" role="alert">
        <p>শব্দটি শুধু বাংলা অক্ষরে লিখুন।</p>
      </div>
    );
  }
  if (kind === 'session') {
    return (
      <div className="contribute-notice contribute-notice--error" role="alert">
        <p>আপনার সাইন-ইনের মেয়াদ শেষ হয়ে গেছে, তাই প্রস্তাবটি জমা হয়নি। আবার সাইন ইন করে জমা দিন।</p>
        <GoogleSignIn />
      </div>
    );
  }
  return (
    <div className="contribute-notice contribute-notice--error" role="alert">
      <p>প্রস্তাবটি জমা দেওয়া যায়নি। ইন্টারনেট সংযোগ দেখে একটু পরে আবার চেষ্টা করুন।</p>
    </div>
  );
}

function NewWordForm({ onOpenWord, onShowMine }) {
  const { user, markSignedOut } = useAuth();
  const [spelling, setSpelling] = useState('');
  const [submitting, setSubmitting] = useState(false);
  // null | { kind: 'success' | 'exists' | 'waiting' | 'invalid' | 'session' | 'failed', word }
  const [outcome, setOutcome] = useState(null);

  async function handleSubmit(e) {
    e.preventDefault();
    const word = spelling.trim();
    if (!word || submitting) return;
    if (LATIN_LETTER.test(word)) {
      setOutcome({ kind: 'invalid', word });
      return;
    }
    setSubmitting(true);
    setOutcome(null);
    try {
      await submitWordCreation(word);
      setOutcome({ kind: 'success', word });
      setSpelling('');
    } catch (err) {
      const kind = outcomeOfError(err);
      // The page still showed a user, but the server has no session for it any more
      if (kind === 'session') markSignedOut();
      setOutcome({ kind, word });
    } finally {
      setSubmitting(false);
    }
  }

  function handleChange(e) {
    setSpelling(e.target.value);
    setOutcome(null); // the message was about the word before this change
  }

  // Once signed in again, the word is still in the field and can be submitted
  const shownOutcome = outcome?.kind === 'session' && user ? null : outcome;

  return (
    <form className="contribute-form" onSubmit={handleSubmit} noValidate>
      <h3 className="contribute-section-title">নতুন শব্দের প্রস্তাব দিন</h3>
      <p className="contribute-hint" id="newWordHint">
        অভিধানে নেই এমন শব্দের প্রস্তাব দিন। শব্দটি মূল রূপে লিখুন — যেমন «বাঁশ», «বাঁশের» নয়।
        একজন পর্যালোচক যাচাই করে শব্দটি অভিধানে যোগ করবেন।
      </p>

      <label className="contribute-label" htmlFor="newWordSpelling">শব্দ</label>
      <input
        id="newWordSpelling"
        className="contribute-input"
        type="text"
        lang="bn"
        value={spelling}
        onChange={handleChange}
        placeholder="যেমন: বাঁশ"
        autoComplete="off"
        autoCapitalize="none"
        spellCheck={false}
        enterKeyHint="send"
        aria-describedby="newWordHint"
        aria-invalid={shownOutcome?.kind === 'invalid' ? true : undefined}
        autoFocus
      />

      {shownOutcome && (
        <Outcome outcome={shownOutcome} onOpenWord={onOpenWord} onShowMine={onShowMine} />
      )}

      <button
        className="contribute-submit"
        type="submit"
        disabled={submitting || !spelling.trim()}
      >
        {submitting ? 'জমা হচ্ছে…' : 'প্রস্তাব জমা দিন'}
      </button>
    </form>
  );
}

function MySubmissions() {
  const [requests, setRequests] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);

  useEffect(() => {
    getMyRequests()
      .then(setRequests)
      .catch(() => setError('জমা দেওয়া তথ্য লোড করা যায়নি'))
      .finally(() => setLoading(false));
  }, []);

  return (
    <div className="my-submissions">
      <h3 className="contribute-section-title">আমার জমা</h3>
      {loading && <p className="contribute-hint">লোড হচ্ছে…</p>}
      {error && <p className="contribute-error">{error}</p>}
      {!loading && !error && requests.length === 0 && (
        <p className="contribute-hint">পর্যালোচনার অপেক্ষায় কোনো প্রস্তাব নেই।</p>
      )}
      {requests.length > 0 && (
        <>
          <p className="contribute-hint">
            এগুলো পর্যালোচনার অপেক্ষায় আছে। অনুমোদন পেলে শব্দটি অভিধানে যোগ হয় এবং এই তালিকা থেকে সরে যায়।
          </p>
          <ul className="submissions-list">
            {requests.map(r => (
              <li key={r.id} className="submission-item">
                <span className="submission-tag">{TARGET_LABEL[r.targetType] || r.targetType}</span>
                <span className="submission-op">{OP_LABEL[r.operation] || r.operation}</span>
                {r.requestBody?.spelling && (
                  <span className="submission-word">{r.requestBody.spelling}</span>
                )}
                {r.requestBody?.text && (
                  <span className="submission-text">{r.requestBody.text}</span>
                )}
              </li>
            ))}
          </ul>
        </>
      )}
    </div>
  );
}

// onOpenWord(spelling) opens a word of the dictionary
export default function ContributePanel({ onOpenWord }) {
  const [tab, setTab] = useState('new'); // 'new' | 'mine'

  return (
    <div className="contribute-panel">
      <h2 className="contribute-title">অবদান</h2>
      <div className="contribute-tabs">
        <button
          className={`contribute-tab${tab === 'new' ? ' active' : ''}`}
          onClick={() => setTab('new')}
        >
          নতুন শব্দ
        </button>
        <button
          className={`contribute-tab${tab === 'mine' ? ' active' : ''}`}
          onClick={() => setTab('mine')}
        >
          আমার জমা
        </button>
      </div>
      {tab === 'new'
        ? <NewWordForm onOpenWord={onOpenWord} onShowMine={() => setTab('mine')} />
        : <MySubmissions />}
    </div>
  );
}
