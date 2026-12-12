// A section that is not built yet (idioms, proverbs): says so, and points back to the dictionary.
const PAGES = {
  idioms: {
    kicker: 'Idioms',
    title: 'বাগধারা',
    text: 'অর্থ, আক্ষরিক মানে আর উদাহরণসহ বাগধারার সংগ্রহ তৈরি হচ্ছে।',
    example: 'যেমন: অমাবস্যার চাঁদ — দুর্লভ বস্তু',
  },
  proverbs: {
    kicker: 'Proverbs',
    title: 'প্রবাদ',
    text: 'অর্থ আর উদাহরণসহ প্রবাদের সংগ্রহ তৈরি হচ্ছে।',
    example: 'যেমন: যত গর্জে তত বর্ষে না — আড়ম্বরের তুলনায় কম কাজ',
  },
};

export default function ComingSoonPage({ section, onBack }) {
  const page = PAGES[section];
  if (!page) return null;
  return (
    <div className="article coming-soon">
      <div className="article-kicker">{page.kicker}</div>
      <h1 className="article-headline">{page.title}</h1>
      <div className="article-deck">শিগগিরই আসছে।</div>
      <p className="def-graf">{page.text}</p>
      <p className="example-graf">{page.example}</p>
      <button type="button" className="coming-soon-back" onClick={onBack}>অভিধানে ফিরুন →</button>
    </div>
  );
}
