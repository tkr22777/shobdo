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

import org.mockito.ArgumentCaptor;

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

    // ─── NFC: ড় ঢ় য় typed precomposed must meet the nukta form ────────────────────
    private static final String PRECOMPOSED = "ছা\u09dcা";          // ছাড়া with U+09DC
    private static final String NUKTA = "ছা\u09a1\u09bcা";         // ছাড়া as U+09A1 U+09BC (NFC)

    @Test
    public void getWordBySpelling_precomposedInput_looksUpTheNfcSpelling() {
        final Word stored = Word.builder().id(WORD_ID).spelling(NUKTA).build();
        when(mockWordStore.getBySpelling(NUKTA)).thenReturn(stored);

        assertEquals(WORD_ID, wordLogic.getWordBySpelling(PRECOMPOSED).getId());
        verify(mockWordStore).getBySpelling(NUKTA);
        verify(mockWordCache).getBySpelling(NUKTA);
    }

    @Test
    public void createWord_precomposedSpelling_isCheckedAndStoredAsNfc() {
        when(mockWordStore.getBySpelling(anyString())).thenReturn(null);
        when(mockWordStore.getById(anyString())).thenReturn(null);
        when(mockWordStore.create(any())).thenAnswer(i -> i.getArguments()[0]);

        final Word created = wordLogic.createWord(Word.builder().spelling(PRECOMPOSED).build());

        assertEquals(NUKTA, created.getSpelling());
        verify(mockWordStore).getBySpelling(NUKTA); // duplicate check uses the NFC form
    }

    @Test(expected = IllegalArgumentException.class)
    public void createWord_precomposedSpellingOfAnExistingWord_isRejectedAsDuplicate() {
        when(mockWordStore.getBySpelling(NUKTA)).thenReturn(Word.builder().id(WORD_ID).spelling(NUKTA).build());
        wordLogic.createWord(Word.builder().spelling(PRECOMPOSED).build());
    }

    @Test
    public void searchWords_precomposedQuery_searchesTheNfcForm() {
        when(mockWordStore.searchWords(anyString(), anyInt())).thenReturn(new ArrayList<>());
        wordLogic.searchWords(PRECOMPOSED);
        verify(mockWordStore).searchWords(eq(NUKTA), anyInt());
    }

    // ─── a changed word must not keep showing stale search answers ────────────────
    @Test
    public void searchWords_returnsTheStoreMatchesRankedBestFirst() {
        when(mockWordStore.searchWords(eq("কর"), anyInt())).thenReturn(Arrays.asList(
            Word.builder().spelling("কর গোনা").build(),
            Word.builder().spelling("করা").build()));

        final List<Word> result = wordLogic.searchWords("কর");

        assertEquals("করা", result.get(0).getSpelling());
        assertEquals("কর গোনা", result.get(1).getSpelling());
    }

    @Test
    public void createWord_dropsTheCachedSearchAnswersTheNewWordBelongsIn() {
        wordLogic.createWord(Word.builder().spelling("কর").build());

        verify(mockWordCache).invalidateSearchString("ক");
        verify(mockWordCache).invalidateSearchString("কর");
    }

    @Test
    public void updateWord_dropsTheCachedSearchAnswersOfTheOldAndTheNewSpelling() {
        when(mockWordStore.getById(WORD_ID)).thenReturn(Word.builder().id(WORD_ID).spelling("কর").build());

        wordLogic.updateWord(Word.builder().id(WORD_ID).spelling("বই").build());

        verify(mockWordCache).invalidateSearchString("কর");
        verify(mockWordCache).invalidateSearchString("বই");
    }

    @Test
    public void deleteWord_dropsTheCachedSearchAnswersTheWordWasIn() {
        when(mockWordStore.getById(WORD_ID)).thenReturn(Word.builder().id(WORD_ID).spelling("কর").build());

        wordLogic.deleteWord(WORD_ID);

        verify(mockWordCache).invalidateSearchString("ক");
        verify(mockWordCache).invalidateSearchString("কর");
    }

    // ─── word of the day indexes among ACTIVE words only ──────────────────────────
    @Test
    public void getWordOfDay_usesTheActiveCount_notTheCountOfAllDocuments() {
        when(mockWordStore.count()).thenReturn(1_000_000L);  // includes soft-deleted documents
        when(mockWordStore.countActive()).thenReturn(10L);
        when(mockWordStore.getWordAtIndex(anyInt())).thenReturn(Word.builder().id(WORD_ID).spelling(spelling).build());

        wordLogic.getWordOfDay();

        final ArgumentCaptor<Integer> index = ArgumentCaptor.forClass(Integer.class);
        verify(mockWordStore).getWordAtIndex(index.capture());
        assertTrue("index must be < active count", index.getValue() >= 0 && index.getValue() < 10);
    }
}
