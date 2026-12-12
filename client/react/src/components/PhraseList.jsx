import { serverDownMessage } from '../lib/serverDown';

// The left list in the idioms and proverbs sections: one row per phrase, its first meaning below.
export default function PhraseList({ results, failed, query, selectedId, onSelect }) {
  if (!results || results.length === 0) {
    if (failed && query && query.trim()) {
      return (
        <ul id="wordList">
          <li className="no-results" role="status">
            <strong>খোঁজা যাচ্ছে না</strong>
            {serverDownMessage()}
          </li>
        </ul>
      );
    }
    if (query && query.trim() && results) {
      return (
        <ul id="wordList">
          <li className="no-results">
            <strong>কোনো ফলাফল নেই</strong>
            {'“'}{query}{'”'} দিয়ে কিছু পাওয়া যায়নি।
          </li>
        </ul>
      );
    }
    return <ul id="wordList"></ul>;
  }

  return (
    <ul id="wordList">
      {results.map(p => (
        <li key={p.id} className={`word-card phrase-card${p.id === selectedId ? ' active' : ''}`}>
          <button type="button" className="phrase-card-btn" onClick={() => onSelect(p)}>
            <span className="wc-word">{p.text}</span>
            {p.meaning && <span className="phrase-card-meaning">{p.meaning}</span>}
          </button>
        </li>
      ))}
    </ul>
  );
}
