import BetaTag from './BetaTag';
// The row of sections under the word-of-the-day strip: Bangla name over a small English one.
export const SECTIONS = [
  { id: 'dictionary', label: 'অভিধান', en: 'Dictionary' },
  { id: 'idioms', label: 'বাগধারা', en: 'Idioms', beta: true },
  { id: 'proverbs', label: 'প্রবাদ', en: 'Proverbs', beta: true },
  { id: 'liked', label: 'পছন্দের শব্দ', en: 'Liked words' },
];

export default function SectionsBar({ active, onSelect }) {
  return (
    <nav className="sections-bar" aria-label="বিভাগ">
      <div className="sections-inner">
        {SECTIONS.map(s => (
          <button
            key={s.id}
            type="button"
            className="section-item"
            aria-current={s.id === active ? 'page' : undefined}
            onClick={() => onSelect(s.id)}
          >
            <span className="section-label">{s.label}{s.beta && <BetaTag />}</span>
            <span className="section-en" aria-hidden="true">{s.en}</span>
          </button>
        ))}
      </div>
    </nav>
  );
}
