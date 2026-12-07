package unit;

import org.junit.Test;
import word.caches.WordCache;
import word.objects.Word;

import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class WordCacheTest {

    private static Word word(final String spelling) {
        return Word.builder().id("WD-" + spelling).spelling(spelling).build();
    }

    @Test
    public void words_neverExceedTheLimit() {
        final WordCache cache = new WordCache(100, 100);
        for (int i = 0; i < 1000; i++) cache.cacheBySpelling(word("শব্দ" + i));
        assertTrue(cache.cachedWords() <= 100);
    }

    @Test
    public void searches_neverExceedTheLimit() {
        final WordCache cache = new WordCache(100, 50);
        for (int i = 0; i < 1000; i++) cache.cacheWordsForSearchString("ক" + i, Collections.singletonList(word("ক")));
        assertTrue(cache.cachedSearches() <= 50);
    }

    @Test
    public void aRecentlyUsedWord_staysWhenOthersArrive() {
        final WordCache cache = new WordCache(10, 10);
        cache.cacheBySpelling(word("জল"));
        for (int i = 0; i < 100; i++) {
            assertNotNull(cache.getBySpelling("জল")); // keeps it recently used
            cache.cacheBySpelling(word("শব্দ" + i));
        }
        assertNotNull(cache.getBySpelling("জল"));
    }

    @Test
    public void invalidateAndFlush_removeEntries() {
        final WordCache cache = new WordCache(10, 10);
        final Word w = word("মা");
        cache.cacheBySpelling(w);
        cache.cacheWordsForSearchString("মা", Collections.singletonList(w));
        cache.invalidateBySpelling(w);
        cache.invalidateSearchString("মা");
        assertNull(cache.getBySpelling("মা"));
        assertNull(cache.getWordsForSearchString("মা"));

        cache.cacheBySpelling(w);
        cache.flushCache();
        assertEquals(0, cache.cachedWords());
    }
}
