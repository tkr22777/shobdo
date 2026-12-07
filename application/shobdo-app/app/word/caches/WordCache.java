package word.caches;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import utilities.*;
import word.objects.Word;

import java.util.List;

/**
 * In-memory caches of words by spelling and of search answers, per instance. Both have an upper
 * limit and drop the least recently used entries when full, so crawlers walking every word page
 * cannot fill the heap.
 */
public class WordCache {

    private static final ShobdoLogger log = new ShobdoLogger(WordCache.class);

    private final Cache<String, Word> wordsBySpelling;
    private final Cache<String, List<Word>> searchResults;

    private static WordCache instance;

    public WordCache(final int maxWords, final int maxSearches) {
        this.wordsBySpelling = CacheBuilder.newBuilder().maximumSize(maxWords).build();
        this.searchResults = CacheBuilder.newBuilder().maximumSize(maxSearches).build();
    }

    public synchronized static WordCache getCache() {
        if (instance == null) {
            instance = new WordCache(Constants.CACHE_MAX_WORDS, Constants.CACHE_MAX_SEARCHES);
            log.info("@WC001 Initialized in-memory word cache");
        }
        return instance;
    }

    public Word getBySpelling(final String spelling) {
        if (spelling == null) {
            return null;
        }
        return wordsBySpelling.getIfPresent(getKeyForSpelling(spelling));
    }

    public void cacheBySpelling(final Word word) {
        if (word == null) {
            return;
        }
        wordsBySpelling.put(getKeyForSpelling(word.getSpelling()), word);
    }

    public void invalidateBySpelling(final Word word) {
        if (word == null) {
            return;
        }
        wordsBySpelling.invalidate(getKeyForSpelling(word.getSpelling()));
    }

    public List<Word> getWordsForSearchString(final String searchString) {
        if (searchString == null) {
            return null;
        }
        return searchResults.getIfPresent(getKeyForSearchString(searchString));
    }

    public void cacheWordsForSearchString(final String searchString, final List<Word> words) {
        if (searchString == null || words == null) {
            return;
        }
        searchResults.put(getKeyForSearchString(searchString), words);
        log.debug("@WC011 Storing search results on cache. Count: " + words.size() + ".");
    }

    public void invalidateSearchString(final String searchString) {
        if (searchString == null) {
            return;
        }
        searchResults.invalidate(getKeyForSearchString(searchString));
    }

    public long cachedWords() {
        return wordsBySpelling.size();
    }

    public long cachedSearches() {
        return searchResults.size();
    }

    private String getKeyForSpelling(String spelling) {
        return String.format("SP_%s", spelling);
    }

    private String getKeyForSearchString(String searchString) {
        return String.format("SS_%s", searchString);
    }

    public void printCacheInfo() {
        log.info("@WC014 cached words: " + cachedWords() + ", cached search results: " + cachedSearches());
    }

    public void flushCache() {
        wordsBySpelling.invalidateAll();
        searchResults.invalidateAll();
        log.info("@WC013 Cache flushed");
    }
}
