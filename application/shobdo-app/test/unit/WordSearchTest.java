package unit;

import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import utilities.Constants;
import word.caches.WordCache;
import word.objects.Word;
import word.search.WordSearch;
import word.stores.WordStore;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.*;

public class WordSearchTest {

    private static final String PRECOMPOSED = "ছাড়া";      // ড় as one character
    private static final String NUKTA = "ছাড়া";      // ড় as ড + nukta (the NFC form)

    private WordStore store;
    private WordCache cache;
    private WordSearch wordSearch;

    @Before
    public void setup() {
        store = mock(WordStore.class);
        cache = mock(WordCache.class);
        wordSearch = new WordSearch(store, cache);
        when(store.searchWords(anyString(), anyInt())).thenReturn(new ArrayList<>());
    }

    private static List<Word> words(final String... spellings) {
        return Arrays.stream(spellings)
            .map(spelling -> Word.builder().id("WD-" + spelling).spelling(spelling).build())
            .collect(Collectors.toList());
    }

    private static List<String> spellings(final List<Word> words) {
        return words.stream().map(Word::getSpelling).collect(Collectors.toList());
    }

    /** n words that all start with the prefix. */
    private static List<Word> wordsStartingWith(final String prefix, final int n) {
        final List<Word> result = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            result.add(Word.builder().spelling(prefix + (char) ('ক' + i % 30) + i).build());
        }
        return result;
    }

    // ─── search ───────────────────────────────────────────────────────────────────

    @Test
    public void search_emptyOrBlankQuery_returnsNothingWithoutTouchingStoreOrCache() {
        assertTrue(wordSearch.search(null).isEmpty());
        assertTrue(wordSearch.search("").isEmpty());
        assertTrue(wordSearch.search("   ").isEmpty());
        verifyZeroInteractions(store, cache);
    }

    @Test
    public void search_returnsTheMatchesRankedBestFirst() {
        when(store.searchWords(eq("কর"), anyInt())).thenReturn(words("কর আদায়", "করা", "কর"));

        assertEquals(Arrays.asList("কর", "করা", "কর আদায়"), spellings(wordSearch.search("কর")));
    }

    @Test
    public void search_readsAllMatchesFromTheStore_notOnlyAsManyAsItReturns() {
        wordSearch.search("কর");

        verify(store).searchWords("কর", Constants.SEARCH_CANDIDATE_LIMIT);
        assertTrue(Constants.SEARCH_CANDIDATE_LIMIT > Constants.SEARCH_SPELLING_LIMIT);
    }

    @Test
    public void search_returnsAtMostTheSearchLimit() {
        when(store.searchWords(eq("ক"), anyInt()))
            .thenReturn(wordsStartingWith("ক", Constants.SEARCH_SPELLING_LIMIT + 5));

        assertEquals(Constants.SEARCH_SPELLING_LIMIT, wordSearch.search("ক").size());
    }

    @Test
    public void search_normalisesTheQueryToNfc_forStoreAndCache() {
        when(store.searchWords(eq(NUKTA), anyInt())).thenReturn(words(NUKTA));

        wordSearch.search(PRECOMPOSED);

        verify(cache).getWordsForSearchString(NUKTA);
        verify(store).searchWords(eq(NUKTA), anyInt());
        verify(cache).cacheWordsForSearchString(eq(NUKTA), anyListOf(Word.class));
    }

    @Test
    public void search_cachedAnswer_isReturnedWithoutAskingTheStore() {
        final List<Word> cached = words("করা");
        when(cache.getWordsForSearchString("কর")).thenReturn(cached);

        assertEquals(cached, wordSearch.search("কর"));
        verifyZeroInteractions(store);
    }

    @Test
    public void search_storesTheRankedAnswerInTheCache() {
        when(store.searchWords(eq("কর"), anyInt())).thenReturn(words("কর গোনা", "করা"));

        final List<Word> result = wordSearch.search("কর");

        verify(cache).cacheWordsForSearchString("কর", result);
        assertEquals(Arrays.asList("করা", "কর গোনা"), spellings(result));
    }

    @Test
    public void search_noMatches_returnsNothingAndCachesNothing() {
        assertTrue(wordSearch.search("কর").isEmpty());
        verify(cache, never()).cacheWordsForSearchString(anyString(), anyListOf(Word.class));
    }

    @Test
    public void search_storeReturnsNull_isTreatedAsNoMatches() {
        when(store.searchWords(anyString(), anyInt())).thenReturn(null);

        assertTrue(wordSearch.search("কর").isEmpty());
    }

    // ─── forget ───────────────────────────────────────────────────────────────────

    @Test
    public void forget_dropsTheCachedAnswerOfEveryPrefixOfTheSpelling() {
        wordSearch.forget("করা");

        verify(cache).invalidateSearchString("ক");
        verify(cache).invalidateSearchString("কর");
        verify(cache).invalidateSearchString("করা");
        verifyNoMoreInteractions(cache);
    }

    @Test
    public void forget_usesTheNfcFormOfTheSpelling() {
        wordSearch.forget(PRECOMPOSED);

        verify(cache).invalidateSearchString(NUKTA);
        verify(cache, never()).invalidateSearchString(PRECOMPOSED);
    }

    @Test
    public void forget_nullSpelling_doesNothing() {
        wordSearch.forget(null);

        verifyZeroInteractions(cache);
    }

    // ─── warmCache ────────────────────────────────────────────────────────────────

    @Test
    public void warmCache_cachesTheRankedAnswerOfEveryLetterThatHasWords() {
        when(store.searchWords(eq("ক"), anyInt())).thenReturn(words("কর গোনা", "করা"));
        when(store.searchWords(eq("ব"), anyInt())).thenReturn(words("বই"));

        final int cached = wordSearch.warmCache(0);

        assertEquals(2, cached);
        final ArgumentCaptor<List<Word>> answer = listCaptor();
        verify(cache).cacheWordsForSearchString(eq("ক"), answer.capture());
        assertEquals(Arrays.asList("করা", "কর গোনা"), spellings(answer.getValue()));
        verify(cache).cacheWordsForSearchString(eq("ব"), anyListOf(Word.class));
        verify(cache, times(2)).cacheWordsForSearchString(anyString(), anyListOf(Word.class));
    }

    @Test
    public void warmCache_asksTheStoreOncePerLetter_oneAfterTheOther() {
        final List<String> asked = new ArrayList<>();
        final List<String> threads = new ArrayList<>();
        when(store.searchWords(anyString(), anyInt())).thenAnswer(call -> {
            asked.add(call.getArgument(0));
            threads.add(Thread.currentThread().getName());
            return new ArrayList<>();
        });

        wordSearch.warmCache(0);

        assertEquals(word.search.PrefixGroups.banglaLetters(), asked);
        assertEquals(1, threads.stream().distinct().count()); // the calling thread only
    }

    @Test
    public void warmCache_alsoCachesLongerPrefixesThatMatchManyWords_withoutAskingTheStoreAgain() {
        final List<Word> underK = new ArrayList<>(wordsStartingWith("কা", Constants.SEARCH_WARM_MIN_GROUP_SIZE));
        underK.addAll(wordsStartingWith("কি", Constants.SEARCH_WARM_MIN_GROUP_SIZE - 1));
        when(store.searchWords(eq("ক"), anyInt())).thenReturn(underK);

        final int cached = wordSearch.warmCache(0);

        assertEquals(2, cached); // ক and কা; কি is one word short
        final ArgumentCaptor<List<Word>> answer = listCaptor();
        verify(cache).cacheWordsForSearchString(eq("কা"), answer.capture());
        assertEquals(Constants.SEARCH_SPELLING_LIMIT, answer.getValue().size());
        assertTrue(spellings(answer.getValue()).stream().allMatch(s -> s.startsWith("কা")));
        verify(cache, never()).cacheWordsForSearchString(eq("কি"), anyListOf(Word.class));
        verify(store, never()).searchWords(eq("কা"), anyInt());
    }

    @Test
    public void warmCache_skipsLongerPrefixes_whenTheLetterListWasCutOff() {
        // a cut-off list would make the groups below it incomplete
        when(store.searchWords(eq("ক"), anyInt()))
            .thenReturn(Collections.nCopies(Constants.SEARCH_CANDIDATE_LIMIT, Word.builder().spelling("কাক").build()));

        assertEquals(1, wordSearch.warmCache(0));
        verify(cache, never()).cacheWordsForSearchString(eq("কা"), anyListOf(Word.class));
    }

    @Test
    public void warmCache_aLetterThatFails_doesNotStopTheOthers() {
        when(store.searchWords(eq("ক"), anyInt())).thenThrow(new RuntimeException("database down"));
        when(store.searchWords(eq("ব"), anyInt())).thenReturn(words("বই"));

        assertEquals(1, wordSearch.warmCache(0));
        verify(cache).cacheWordsForSearchString(eq("ব"), anyListOf(Word.class));
    }

    @Test
    public void warmCache_stopsWhenTheThreadIsInterrupted_andKeepsTheInterruptFlag() {
        when(store.searchWords(eq("অ"), anyInt())).thenAnswer(call -> {
            Thread.currentThread().interrupt(); // as the shutdown hook does
            return words("অজ");
        });

        final int cached = wordSearch.warmCache(0);

        assertEquals(1, cached);
        verify(store, times(1)).searchWords(anyString(), anyInt()); // stopped after the first letter
        assertTrue(Thread.interrupted()); // also clears the flag for the next test
    }

    @SuppressWarnings("unchecked")
    private static ArgumentCaptor<List<Word>> listCaptor() {
        return ArgumentCaptor.forClass((Class) List.class);
    }
}
