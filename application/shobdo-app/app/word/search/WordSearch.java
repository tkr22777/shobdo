package word.search;

import utilities.BanglaUtil;
import utilities.Constants;
import utilities.ShobdoLogger;
import word.caches.WordCache;
import word.objects.Word;
import word.stores.WordStore;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Prefix search over spellings: reads the matches from the store, ranks them with
 * {@link SearchRanker} and keeps the ranked answer in the cache.
 */
public class WordSearch {

    private static final ShobdoLogger logger = new ShobdoLogger(WordSearch.class);

    private final WordStore wordStore;
    private final WordCache wordCache;

    public WordSearch(final WordStore wordStore, final WordCache wordCache) {
        this.wordStore = wordStore;
        this.wordCache = wordCache;
    }

    /** The best matches (id + spelling) for what the user typed, best first. */
    public List<Word> search(final String rawQuery) {
        if (rawQuery == null || rawQuery.trim().length() == 0) {
            return new ArrayList<>();
        }
        final String query = BanglaUtil.normalize(rawQuery);

        final List<Word> cached = wordCache.getWordsForSearchString(query);
        if (cached != null && cached.size() > 0) {
            return cached;
        }

        final List<Word> ranked = SearchRanker.rank(query, candidatesFor(query), Constants.SEARCH_SPELLING_LIMIT);
        if (ranked.size() > 0) {
            wordCache.cacheWordsForSearchString(query, ranked);
        }
        logger.info("@WS001 search \"" + query + "\" returned " + ranked.size() + " words from the database");
        return ranked;
    }

    /** Drops the cached answers that the word with this spelling can appear in. Call after a word changes. */
    public void forget(final String spelling) {
        for (final String prefix : PrefixGroups.allPrefixes(BanglaUtil.normalize(spelling))) {
            wordCache.invalidateSearchString(prefix);
        }
    }

    /**
     * Computes the answers for the most expensive searches ahead of time: every letter, and the
     * longer prefixes below it that still match many words. One letter at a time, with a pause in
     * between, so it never competes with live requests. Returns the number of prefixes cached.
     */
    public int warmCache(final long pauseMillis) {
        int cached = 0;
        try {
            for (final String letter : PrefixGroups.banglaLetters()) {
                cached += warmLetter(letter);
                Thread.sleep(pauseMillis);
            }
            logger.info("@WS002 search cache warmed: " + cached + " prefixes");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            logger.info("@WS003 search cache warm-up interrupted after " + cached + " prefixes");
        }
        return cached;
    }

    private int warmLetter(final String letter) {
        try {
            final List<Word> candidates = candidatesFor(letter);
            if (candidates.isEmpty()) {
                return 0;
            }
            int cached = cacheRanked(letter, candidates);
            if (candidates.size() < Constants.SEARCH_CANDIDATE_LIMIT) { // a cut-off list would give wrong groups
                final Map<String, List<Word>> groups = PrefixGroups.byPrefix(
                    candidates, Constants.SEARCH_WARM_PREFIX_LENGTH, Constants.SEARCH_WARM_MIN_GROUP_SIZE);
                for (final Map.Entry<String, List<Word>> group : groups.entrySet()) {
                    cached += cacheRanked(group.getKey(), group.getValue());
                }
            }
            return cached;
        } catch (RuntimeException e) {
            logger.error("@WS004 could not warm the search cache for \"" + letter + "\": " + e.getMessage());
            return 0;
        }
    }

    private int cacheRanked(final String prefix, final List<Word> candidates) {
        wordCache.cacheWordsForSearchString(
            prefix, SearchRanker.rank(prefix, candidates, Constants.SEARCH_SPELLING_LIMIT));
        return 1;
    }

    private List<Word> candidatesFor(final String prefix) {
        final List<Word> candidates = wordStore.searchWords(prefix, Constants.SEARCH_CANDIDATE_LIMIT);
        return candidates == null ? new ArrayList<>() : candidates;
    }
}
