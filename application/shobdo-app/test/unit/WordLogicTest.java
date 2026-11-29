package unit;

import exceptions.EntityDoesNotExist;
import word.caches.RandomWordPool;
import word.caches.WordCache;
import word.stores.WordStore;
import word.WordLogic;
import word.objects.Word;
import org.junit.Before;
import org.junit.Ignore;
import org.junit.Test;
import utilities.Constants;
import utilities.ShobdoLogger;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.mockito.Mockito.*;
import static org.junit.Assert.*;

public class WordLogicTest {

    public ShobdoLogger log = new ShobdoLogger(WordLogicTest.class);

    private WordLogic wordLogic;
    private WordStore mockWordStore;
    private WordCache mockWordCache;

    private String spelling = "পিটন";
    private Word theWord;

    private static final String WORD_ID = "WD-test-id";

    private void setupMocks() {
        mockWordStore = mock(WordStore.class);
        mockWordCache = mock(WordCache.class);
        wordLogic = new WordLogic(mockWordStore, mockWordCache);
    }

    private void setupObjects() {
        theWord = Word.builder()
            .spelling(spelling)
            .build();
    }

    @Before
    public void setup() {
        setupMocks();
        setupObjects();
    }

    //Create word
    @Test
    public void createWord_wordIdIsNotSet_createWordDaoCalled() {
        when(mockWordStore.create(any())).thenReturn(theWord);
        when(mockWordStore.getById(anyString())).thenReturn(null);
        wordLogic.createWord(theWord);
        verify(mockWordStore, times(1)).create(any(Word.class));
        verify(mockWordCache, times(1)).cacheBySpelling(any(Word.class));
    }

    @Test(expected = IllegalArgumentException.class)
    public void createWord_wordIdIsSet_throwsIAE() {
        theWord.setId("WD_ID_SET");
        wordLogic.createWord(theWord);
    }

    @Test(expected = IllegalArgumentException.class)
    public void getWordBySpelling_spellingIsNull_throwsException() throws IOException {
        wordLogic.getWordBySpelling(null);
    }

    @Test
    public void getWordBySpelling_foundCached_doNotCallDB() throws IOException {
        when(mockWordCache.getBySpelling(spelling)).thenReturn(theWord);
        wordLogic.getWordBySpelling(spelling);
        verify(mockWordStore, never()).getBySpelling(anyString());
        verify(mockWordCache, never()).cacheBySpelling(any(Word.class));
    }

    @Test
    public void getWordBySpelling_notCached_callDatabaseAndCache() throws IOException {
        when(mockWordCache.getBySpelling(spelling)).thenReturn(null);
        when(mockWordStore.getBySpelling(spelling)).thenReturn(theWord);
        wordLogic.getWordBySpelling(spelling);
        verify(mockWordStore, times(1) ).getBySpelling(spelling);
        verify(mockWordCache, times(1) ).cacheBySpelling(theWord);
    }

    // ─── getRandomWord / fillRandomWordPool ───────────────────────────────────

    @Test
    public void getRandomWord_poolReady_servesFromPool() {
        final RandomWordPool mockPool = mock(RandomWordPool.class);
        when(mockPool.getRandom()).thenReturn(theWord);
        final WordLogic wl = new WordLogic(mockWordStore, mockWordCache, mockPool);

        final Word result = wl.getRandomWord();

        assertEquals(theWord, result);
        verify(mockWordStore, never()).getRandomWord();
    }

    @Test
    public void getRandomWord_poolEmpty_fallsBackToStore() {
        final RandomWordPool mockPool = mock(RandomWordPool.class);
        when(mockPool.getRandom()).thenReturn(null);
        when(mockWordStore.getRandomWord()).thenReturn(theWord);
        final WordLogic wl = new WordLogic(mockWordStore, mockWordCache, mockPool);

        final Word result = wl.getRandomWord();

        assertEquals(theWord, result);
        verify(mockWordStore, times(1)).getRandomWord();
    }

    @Test
    public void fillRandomWordPool_storeReturnsWords_poolFilled() {
        final RandomWordPool mockPool = mock(RandomWordPool.class);
        // Return POOL_SIZE words in one batch so the loop exits immediately (no sleep iterations)
        final List<Word> batch = new ArrayList<>();
        for (int i = 0; i < RandomWordPool.POOL_SIZE; i++) {
            batch.add(Word.builder().spelling("word" + i).build());
        }
        when(mockWordStore.getRandomWords(anyInt())).thenReturn(batch);
        final WordLogic wl = new WordLogic(mockWordStore, mockWordCache, mockPool);

        wl.fillRandomWordPool();

        verify(mockPool, times(1)).clear();
        verify(mockPool, atLeastOnce()).addWord(any(Word.class));
    }

    @Test
    public void fillRandomWordPool_storeThrows_doesNotPropagateException() {
        final RandomWordPool mockPool = mock(RandomWordPool.class);
        when(mockWordStore.getRandomWords(anyInt())).thenThrow(new RuntimeException("DB error"));
        final WordLogic wl = new WordLogic(mockWordStore, mockWordCache, mockPool);

        // must not throw
        wl.fillRandomWordPool();

        verify(mockPool, times(1)).clear();
        verify(mockPool, never()).addWord(any());
    }

    @Test
    public void activeWordCount_delegatesToStoreActiveCount() {
        when(mockWordStore.countActive()).thenReturn(107908L);
        assertEquals(107908L, wordLogic.activeWordCount());
        verify(mockWordStore, times(1)).countActive();
        verify(mockWordStore, never()).count();
    }
}
