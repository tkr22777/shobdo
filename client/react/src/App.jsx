import { useState, useEffect, useRef, useCallback } from 'react';
import { Helmet } from 'react-helmet-async';
import { searchWords, getWordDetail, searchPhrases, getPhrase, getRandomPhrase } from './api';
import { RidmikParser } from './lib/ridmik';
import { useLocalStorage } from './hooks/useLocalStorage';
import { usePhoneticData } from './hooks/usePhoneticData';
import { planSearch } from './lib/phonetic/searchPlan';
import { useAuth } from './context/AuthContext';
import Masthead from './components/Masthead';
import SectionsBar from './components/SectionsBar';
import SearchBar from './components/SearchBar';
import WordList from './components/WordList';
import PhraseList from './components/PhraseList';
import BetaTag from './components/BetaTag';
import { PHRASE_SECTIONS, isPhraseSection, sectionOfKind } from './lib/phrases';
import WordDetail from './components/WordDetail';
import AdminPanel from './components/AdminPanel';
import ContributePanel from './components/ContributePanel';
import ReviewPanel from './components/ReviewPanel';
import AuthToast from './components/AuthToast';
import { readableUrl } from './lib/shareUrl';

// Parse /bn/word/ধরা  or  /bn-en/word/ধরা  or legacy ?word=ধরা
function parseCurrentUrl() {
  const { pathname, search } = window.location;
  const params = new URLSearchParams(search);
  const match = pathname.match(/^\/([a-z]{2}(?:-[a-z]{2})?)\/word\/(.+)$/);
  if (match) {
    const [, langSegment, encodedSpelling] = match;
    const [lang, targetLang = null] = langSegment.split('-');
    return { lang, targetLang, spelling: decodeURIComponent(encodedSpelling), query: params.get('q') || '' };
  }
  const legacyWord = params.get('word');
  if (legacyWord) return { lang: 'bn', targetLang: null, spelling: legacyWord, query: params.get('q') || '' };
  return { lang: 'bn', targetLang: null, spelling: null, query: params.get('q') || '' };
}

function buildWordUrl(spelling, lang = 'bn', targetLang = null, query = '') {
  const seg = targetLang ? `${lang}-${targetLang}` : lang;
  const url = new URL(window.location.origin);
  url.pathname = `/${seg}/word/${encodeURIComponent(spelling)}`;
  if (query) url.searchParams.set('q', query);
  return url;
}

// On phones the whole page scrolls and the article sits below the word list, so a page that
// opens there could be out of sight. Wider screens always show the article.
function revealArticle() {
  if (!window.matchMedia('(max-width: 640px)').matches) return;
  requestAnimationFrame(() => {
    document.getElementById('wordMeaning')?.scrollIntoView({ block: 'start' });
  });
}

function debounce(fn, ms) {
  let t;
  return (...args) => {
    clearTimeout(t);
    t = setTimeout(() => fn(...args), ms);
  };
}

export default function App() {
  const { user } = useAuth();
  const [searchQuery, setSearchQuery] = useState('');
  const [transliterated, setTransliterated] = useState('');
  const [candidates, setCandidates] = useState([]);
  const [searchResults, setSearchResults] = useState(null); // null = not yet searched
  const [searchFailed, setSearchFailed] = useState(false); // the last search got no answer from the server
  const [selectedSpelling, setSelectedSpelling] = useState(null);
  const [wordDetail, setWordDetail] = useState(null);
  // Idioms and proverbs sections: their own list and the phrase that is open
  const [phraseResults, setPhraseResults] = useState(null);
  const [phraseFailed, setPhraseFailed] = useState(false);
  const [selectedPhrase, setSelectedPhrase] = useState(null);
  const [viewMode, setViewMode] = useState('empty'); // 'empty' | 'word' | 'settings' | 'liked' | 'idioms' | 'proverbs' | 'admin' | 'contribute' | 'review'
  const [panelWidth, setPanelWidth] = useState(260);
  const [theme, setTheme] = useLocalStorage('theme', 'green');

  const searchInputRef = useRef(null);
  const panelRef = useRef(null);
  const handleRef = useRef(null);
  const isInitialLoad = useRef(true);
  // Sound-alike suggestions (রিশি → ঋষি); null until loaded, then search uses it.
  const phonetic = usePhoneticData();
  const phoneticRef = useRef(null);
  phoneticRef.current = phonetic;
  // What a search looks for: the kind of phrase in the idioms/proverbs sections, else words (null).
  // Set on render and, where a handler changes section and searches at once, before that search.
  const phraseKindRef = useRef(null);
  phraseKindRef.current = isPhraseSection(viewMode) ? PHRASE_SECTIONS[viewMode].kind : null;

  // Apply theme to <html>
  useEffect(() => {
    if (theme && theme !== 'green') {
      document.documentElement.setAttribute('data-theme', theme);
    } else {
      document.documentElement.removeAttribute('data-theme');
    }
  }, [theme]);

  const handleThemeChange = useCallback((id) => {
    setTheme(id);
  }, [setTheme]);

  // Runs a Bengali search in the current section: words, or idioms / proverbs
  const runSearch = useCallback(async (bengaliString) => {
    const kind = phraseKindRef.current;
    try {
      if (kind) {
        setPhraseResults((await searchPhrases(bengaliString, kind)) || []);
        setPhraseFailed(false);
      } else {
        setSearchResults((await searchWords(bengaliString)) || []);
        setSearchFailed(false);
      }
    } catch {
      if (kind) { setPhraseResults([]); setPhraseFailed(true); }
      else { setSearchResults([]); setSearchFailed(true); }
    }
  }, []);

  // Search directly with a Bengali string — used by candidate selection
  const performSearchDirect = useCallback(async (bengaliString) => {
    setCandidates([]);
    setTransliterated('অনুসন্ধানকৃত শব্দ: ' + bengaliString);
    await runSearch(bengaliString);
  }, [runSearch]);

  // Core search logic — separated from debouncing
  const performSearch = useCallback(async (query) => {
    if (!query || !query.trim()) {
      setSearchResults(null);
      setPhraseResults(null);
      setTransliterated('');
      setCandidates([]);
      return;
    }
    const { searchString, candidates: choices, converted } =
      planSearch(query, new RidmikParser(), phoneticRef.current);

    setTransliterated(converted ? 'অনুসন্ধানকৃত শব্দ: ' + searchString : '');
    setCandidates(choices);

    // Only hit the API if the resolved string is Bengali (no remaining English)
    if (!/[a-z]/i.test(searchString)) {
      await runSearch(searchString);
    }
  }, [runSearch]);

  const debouncedSearch = useCallback(debounce(performSearch, 120), [performSearch]);

  // When the phonetic data arrives after something was typed in English, offer its words.
  useEffect(() => {
    if (phonetic && /[a-z]/i.test(searchQuery)) performSearch(searchQuery);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [phonetic]);

  // URL sync on mount
  useEffect(() => {
    const { spelling, query, lang } = parseCurrentUrl();
    const isLegacy = !!new URLSearchParams(window.location.search).get('word');

    if (query) {
      setSearchQuery(query);
      performSearch(query);
    }
    if (spelling) {
      if (isLegacy) {
        const canonical = buildWordUrl(spelling, lang, null, query);
        window.history.replaceState({}, '', canonical.toString());
      }
      setSelectedSpelling(spelling);
      setViewMode('word');
      getWordDetail(spelling)
        .then(data => setWordDetail(data))
        .catch(() => {});
    }

    setTimeout(() => { isInitialLoad.current = false; }, 600);
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  // URL sync on state changes (debounced, skip initial load)
  useEffect(() => {
    if (isInitialLoad.current) return;
    const url = selectedSpelling && viewMode === 'word'
      ? buildWordUrl(selectedSpelling, 'bn', null, searchQuery)
      : new URL(`${window.location.origin}/${searchQuery ? '?q=' + encodeURIComponent(searchQuery) : ''}`);
    window.history.replaceState({}, '', url.toString());
  }, [searchQuery, selectedSpelling, viewMode]);

  // Handlers
  const handleCandidateSelect = useCallback((candidate) => {
    setSearchQuery(candidate);
    performSearchDirect(candidate);
  }, [performSearchDirect]);

  const handleDismissCandidates = useCallback(() => {
    setCandidates([]);
  }, []);

  const handleSearchChange = useCallback((val) => {
    setSearchQuery(val);
    if (!val.trim()) {
      setSearchResults(null);
      setPhraseResults(null);
      setTransliterated('');
      setCandidates([]);
      return;
    }
    debouncedSearch(val);
  }, [debouncedSearch]);

  const handleWordSelect = useCallback((word) => {
    setCandidates([]);
    setSelectedSpelling(word.spelling);
    setViewMode('word');
    getWordDetail(word.spelling)
      .then(data => setWordDetail(data))
      .catch(() => {});
  }, []);

  // Used by SearchBar Surprise Me — receives full word object from /random, skips re-fetch
  const handleSurprise = useCallback((wordData) => {
    const spelling = wordData?.spelling;
    if (!spelling) return;
    phraseKindRef.current = null;
    setSearchQuery(spelling);
    setSelectedSpelling(spelling);
    setViewMode('word');
    performSearch(spelling);
    if (wordData?.meanings) {
      setWordDetail(wordData);
    } else {
      getWordDetail(spelling).then(setWordDetail).catch(() => {});
    }
  }, [performSearch]);

  // Used by WotdStrip WOTD click, WotdStrip Surprise Me
  const handleNavigate = useCallback((spelling) => {
    phraseKindRef.current = null;
    setSearchQuery(spelling);
    setSelectedSpelling(spelling);
    setViewMode('word');
    performSearch(spelling);
    getWordDetail(spelling)
      .then(data => setWordDetail(data))
      .catch(() => {});
  }, [performSearch]);

  // Clicking highlighted words or synonym tags in the detail view
  const handleTagClick = useCallback((word) => {
    if (!word) return;
    phraseKindRef.current = null;
    setSearchQuery(word);
    setSelectedSpelling(word);
    setViewMode('word');
    performSearch(word);
    getWordDetail(word)
      .then(data => setWordDetail(data))
      .catch(() => {});
  }, [performSearch]);

  const handleShare = useCallback(() => {
    // The link is to the word only: what was typed in the search box is of no use to the reader
    const url = selectedSpelling && viewMode === 'word'
      ? buildWordUrl(selectedSpelling, 'bn')
      : new URL(window.location.origin);
    navigator.clipboard.writeText(readableUrl(url)).catch(() => {});
  }, [selectedSpelling, viewMode]);

  // Settings and liked words have no address of their own, like the other pages below
  // The sections bar passes reveal=false: switching sections keeps the page where it is.
  const showPage = useCallback((mode, reveal = true) => {
    setViewMode(mode);
    setWordDetail(null);
    setSelectedSpelling(null);
    if (!isInitialLoad.current) {
      window.history.replaceState({}, '', '/');
    }
    if (reveal) revealArticle();
  }, []);

  const handleSettings = useCallback((e) => {
    e?.preventDefault();
    showPage('settings');
  }, [showPage]);

  const handleLiked = useCallback((e) => {
    e?.preventDefault();
    showPage('liked');
  }, [showPage]);

  // The sections bar: the dictionary, idioms, proverbs and liked words. The search text carries over
  // between the dictionary and the phrase sections and is searched again there.
  const handleSection = useCallback((id) => {
    setSelectedPhrase(null);
    // On phones, focusing the box would open the keyboard and scroll the page
    const focusSearch = () => {
      if (!window.matchMedia('(max-width: 640px)').matches) searchInputRef.current?.focus();
    };
    if (id === 'dictionary') {
      if (viewMode !== 'word') showPage('empty', false);
      phraseKindRef.current = null;
      if (searchQuery.trim()) performSearch(searchQuery);
      focusSearch();
    } else {
      showPage(id, false);
      if (id === 'liked') {
        // The word list stays next to the liked words: show the word results for the search text
        phraseKindRef.current = null;
        if (searchQuery.trim()) performSearch(searchQuery);
      } else if (isPhraseSection(id)) {
        phraseKindRef.current = PHRASE_SECTIONS[id].kind;
        setPhraseResults(null);
        if (searchQuery.trim()) performSearch(searchQuery);
        focusSearch();
      }
    }
  }, [viewMode, showPage, searchQuery, performSearch]);

  // A phrase from the list or a word's page opens in its own section
  const handleSelectPhrase = useCallback((summary) => {
    setCandidates([]);
    const section = sectionOfKind(summary.kind);
    if (viewMode !== section) {
      showPage(section);
      phraseKindRef.current = summary.kind;
      if (searchQuery.trim()) performSearch(searchQuery);
    }
    setSelectedPhrase({ ...summary, meanings: summary.meaning ? [{ text: summary.meaning }] : [] });
    getPhrase(summary.id).then(setSelectedPhrase).catch(() => {});
    revealArticle();
  }, [viewMode, showPage, searchQuery, performSearch]);

  const activeSection = viewMode === 'empty' || viewMode === 'word' ? 'dictionary'
    : ['idioms', 'proverbs', 'liked'].includes(viewMode) ? viewMode : null;

  // The random button in the idioms and proverbs sections: a random phrase of that kind,
  // put in the search box like a random word is
  const handleSurprisePhrase = useCallback(() => {
    const kind = phraseKindRef.current;
    if (!kind) return;
    getRandomPhrase(kind).then(phrase => {
      if (!phrase?.id || phraseKindRef.current !== kind) return;
      setSearchQuery(phrase.text);
      performSearch(phrase.text);
      setSelectedPhrase(phrase);
    }).catch(() => {});
  }, [performSearch]);

  // A word opened from the liked-words page; the search text and its results stay as they are
  const handleOpenLikedWord = useCallback((spelling) => {
    phraseKindRef.current = null;
    setSelectedSpelling(spelling);
    setViewMode('word');
    getWordDetail(spelling).then(setWordDetail).catch(() => {});
    revealArticle();
  }, []);

  const handleAdmin = useCallback((e) => {
    e.preventDefault();
    setViewMode('admin');
    setWordDetail(null);
    setSelectedSpelling(null);
    if (!isInitialLoad.current) {
      window.history.replaceState({}, '', '/');
    }
  }, []);

  const handleContribute = useCallback((e) => {
    e.preventDefault();
    setViewMode('contribute');
    setWordDetail(null);
    setSelectedSpelling(null);
    if (!isInitialLoad.current) {
      window.history.replaceState({}, '', '/');
    }
  }, []);

  const handleReview = useCallback((e) => {
    e.preventDefault();
    setViewMode('review');
    setWordDetail(null);
    setSelectedSpelling(null);
    if (!isInitialLoad.current) {
      window.history.replaceState({}, '', '/');
    }
  }, []);

  // Keyboard shortcuts
  useEffect(() => {
    const handler = (e) => {
      const tag = (e.target?.tagName || '').toLowerCase();
      const inInput = tag === 'input' || tag === 'textarea';

      if (e.key === '/' && !inInput) {
        e.preventDefault();
        searchInputRef.current?.focus();
        return;
      }
      if (e.key === 'Escape' && inInput) {
        searchInputRef.current?.blur();
        return;
      }
      if (e.key === 'ArrowDown' && inInput) {
        e.preventDefault();
        const cards = document.querySelectorAll('.word-card');
        if (cards.length) {
          searchInputRef.current?.blur();
          cards[0].click();
        }
        return;
      }
      if (e.key === 'ArrowDown' && !inInput) {
        e.preventDefault();
        const cards = Array.from(document.querySelectorAll('.word-card'));
        if (!cards.length) return;
        const active = document.querySelector('.word-card.active');
        const idx = active ? cards.indexOf(active) : -1;
        const next = cards[Math.min(idx + 1, cards.length - 1)];
        next?.scrollIntoView({ block: 'nearest', behavior: 'smooth' });
        next?.click();
        return;
      }
      if (e.key === 'ArrowUp' && !inInput) {
        e.preventDefault();
        const cards = Array.from(document.querySelectorAll('.word-card'));
        if (!cards.length) return;
        const active = document.querySelector('.word-card.active');
        const idx = active ? cards.indexOf(active) : cards.length;
        const prev = cards[Math.max(idx - 1, 0)];
        prev?.scrollIntoView({ block: 'nearest', behavior: 'smooth' });
        prev?.click();
      }
    };
    document.addEventListener('keydown', handler);
    return () => document.removeEventListener('keydown', handler);
  }, []);

  // Panel resize
  useEffect(() => {
    const handle = handleRef.current;
    if (!handle) return;

    let resizing = false;

    const onDown = (e) => {
      resizing = true;
      handle.classList.add('dragging');
      document.body.style.cursor = 'col-resize';
      document.body.style.userSelect = 'none';
      e.preventDefault();
    };
    const onMove = (e) => {
      if (!resizing || !panelRef.current) return;
      const newWidth = e.clientX - panelRef.current.getBoundingClientRect().left;
      if (newWidth >= 160 && newWidth <= 520) setPanelWidth(newWidth);
    };
    const onUp = () => {
      if (!resizing) return;
      resizing = false;
      handle.classList.remove('dragging');
      document.body.style.cursor = '';
      document.body.style.userSelect = '';
    };

    handle.addEventListener('mousedown', onDown);
    document.addEventListener('mousemove', onMove);
    document.addEventListener('mouseup', onUp);
    return () => {
      handle.removeEventListener('mousedown', onDown);
      document.removeEventListener('mousemove', onMove);
      document.removeEventListener('mouseup', onUp);
    };
  }, []);

  const isWordView = viewMode === 'word' && wordDetail;
  const firstMeaningText = isWordView
    ? Object.values(wordDetail.meanings || {})[0]?.text || ''
    : '';
  const pageTitle = isWordView
    ? `${wordDetail.spelling} - অর্থ ও সংজ্ঞা | শব্দ`
    : viewMode === 'liked'
      ? 'পছন্দের শব্দ | শব্দ'
      : isPhraseSection(viewMode)
        ? `${selectedPhrase ? selectedPhrase.text + ' — ' : ''}${PHRASE_SECTIONS[viewMode].name} | শব্দ`
        : 'শব্দ - বাংলা শব্দকোষ এবং অভিধান | Shobdo - Bengali Dictionary';
  const pageDesc = isWordView
    ? `${wordDetail.spelling} এর অর্থ: ${firstMeaningText}`.slice(0, 160)
    : 'শব্দ - সহজ ও দ্রুত বাংলা শব্দকোষ অনলাইন অভিধান। বাংলা শব্দ খুঁজুন, অর্থ জানুন এবং ব্যবহার শিখুন।';
  const pageUrl = isWordView
    ? `https://www.shobdo.info/bn/word/${encodeURIComponent(wordDetail.spelling)}`
    : 'https://www.shobdo.info/';

  return (
    <>
      <Helmet>
        <title>{pageTitle}</title>
        <meta name="description" content={pageDesc} />
        <meta property="og:title" content={isWordView ? `${wordDetail.spelling} - বাংলা অভিধান` : 'শব্দ - বাংলা শব্দকোষ এবং অভিধান'} />
        <meta property="og:description" content={pageDesc} />
        <meta property="og:url" content={pageUrl} />
        <link rel="canonical" href={pageUrl} />
      </Helmet>
      <Masthead onNavigate={handleNavigate} onShowAccount={handleSettings} onOpenPhrase={handleSelectPhrase} />
      <SectionsBar active={activeSection} onSelect={handleSection} />
      <SearchBar
        value={searchQuery}
        transliterated={transliterated}
        candidates={candidates}
        onChange={handleSearchChange}
        onSurprise={handleSurprise}
        onSurprisePhrase={isPhraseSection(viewMode) ? handleSurprisePhrase : null}
        surpriseLabel={isPhraseSection(viewMode) ? `এলোমেলো ${PHRASE_SECTIONS[viewMode].name}` : undefined}
        onShare={handleShare}
        onCandidateSelect={handleCandidateSelect}
        onDismissCandidates={handleDismissCandidates}
        inputRef={searchInputRef}
      />
      <main className="main-layout">
        <aside
          className="word-list-panel"
          ref={panelRef}
          style={{ width: panelWidth }}
        >
          <div className="list-header">{isPhraseSection(viewMode) ? <>{PHRASE_SECTIONS[viewMode].list} <BetaTag /></> : 'শব্দ তালিকা'}</div>
          <nav aria-label={isPhraseSection(viewMode) ? PHRASE_SECTIONS[viewMode].list : 'শব্দের তালিকা'}>
            {isPhraseSection(viewMode) ? (
              <PhraseList
                results={phraseResults}
                failed={phraseFailed}
                query={searchQuery}
                selectedId={selectedPhrase?.id}
                onSelect={handleSelectPhrase}
              />
            ) : (
              <WordList
                results={searchResults}
                failed={searchFailed}
                query={searchQuery}
                selectedSpelling={selectedSpelling}
                onSelect={handleWordSelect}
              />
            )}
          </nav>
          <div className="panel-resize-handle" ref={handleRef} title="Drag to resize"></div>
        </aside>
        {viewMode === 'admin' ? (
          <AdminPanel />
        ) : viewMode === 'contribute' ? (
          <ContributePanel onOpenWord={handleOpenLikedWord} />
        ) : viewMode === 'review' ? (
          <ReviewPanel />
        ) : (
          <WordDetail
            data={wordDetail}
            viewMode={viewMode}
            onTagClick={handleTagClick}
            onOpenWord={handleOpenLikedWord}
            onShowLiked={handleLiked}
            phrase={selectedPhrase}
          />
        )}
      </main>
      <footer className="site-footer">
        <div className="footer-inner">
          <span className="footer-copy">© ২০২৫ শব্দ</span>
          <div className="footer-theme-swatches">
            {[{ id: 'green',      label: 'পোড়ামাটি', bg: '#F6EEE8', ring: '#C66A42' },
              { id: 'dark',       label: 'তামা',     bg: '#17181A', ring: '#E8A47A' },
              { id: 'gray',       label: 'পাথর',     bg: '#E4E4E8', ring: '#4A7FA0' },
              { id: 'dark-green', label: 'সুন্দরবন',  bg: '#0F1918', ring: '#F0A46A' },
            ].map(t => (
              <button
                key={t.id}
                className={`footer-swatch${theme === t.id ? ' active' : ''}`}
                style={{ background: t.bg, '--swatch-ring': t.ring }}
                title={t.label}
                onClick={() => handleThemeChange(t.id)}
                aria-label={`থিম: ${t.label}`}
              />
            ))}
          </div>
          <div className="footer-links">
            <a href="#" onClick={handleSettings}>সেটিংস</a>
            {user && (
              <>
                <span>·</span>
                <a href="#" onClick={handleContribute}>অবদান</a>
              </>
            )}
            {(user?.role === 'REVIEWER' || user?.role === 'ADMIN' || user?.role === 'OWNER') && (
              <>
                <span>·</span>
                <a href="#" onClick={handleReview}>পর্যালোচনা</a>
              </>
            )}
            {(user?.role === 'ADMIN' || user?.role === 'OWNER') && (
              <>
                <span>·</span>
                <a href="#" onClick={handleAdmin}>অ্যাডমিন</a>
              </>
            )}
          </div>
        </div>
      </footer>
      <AuthToast />
    </>
  );
}
