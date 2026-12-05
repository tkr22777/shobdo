package unit;

import exceptions.EntityDoesNotExist;
import exceptions.LikeLimitReached;
import like.LikeLogic;
import like.objects.Like;
import like.objects.LikedWord;
import like.objects.LikedWords;
import like.stores.LikeStore;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import utilities.Constants;
import word.objects.Meaning;
import word.objects.Word;
import word.stores.WordStore;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class LikeLogicTest {

    private static final String USER_ID = "USR-test-user";
    private static final String WORD_ID = "WD-test-word";
    private static final String OTHER_WORD_ID = "WD-test-other-word";
    private static final int LIMIT = Constants.MAX_LIKES_PER_USER;

    private LikeLogic likeLogic;
    private LikeStore mockLikeStore;
    private WordStore mockWordStore;
    private Like theLike;

    @Before
    public void setup() {
        mockLikeStore = mock(LikeStore.class);
        mockWordStore = mock(WordStore.class);
        likeLogic = new LikeLogic(mockLikeStore, mockWordStore);
        theLike = Like.builder().id("LIK-test-like").userId(USER_ID).wordId(WORD_ID).build();
        // Every word exists unless a test says otherwise
        when(mockWordStore.getById(anyString()))
            .thenAnswer(call -> Word.builder().id((String) call.getArguments()[0]).spelling("শব্দ").build());
    }

    private static Word word(final String id, final String spelling, final Meaning... meanings) {
        final Word word = Word.builder().id(id).spelling(spelling).build();
        for (final Meaning meaning : meanings) {
            word.putMeaning(meaning);
        }
        return word;
    }

    private static Meaning meaning(final String id, final String text, final String partOfSpeech) {
        return Meaning.builder().id(id).text(text).partOfSpeech(partOfSpeech).build();
    }

    @Test
    public void addLike_notLikedYet_storesOneLikeForTheUserAndWord() {
        when(mockLikeStore.getLike(USER_ID, WORD_ID)).thenReturn(null);

        likeLogic.addLike(USER_ID, WORD_ID);

        final ArgumentCaptor<Like> captor = ArgumentCaptor.forClass(Like.class);
        verify(mockLikeStore, times(1)).createLike(captor.capture());
        assertEquals(USER_ID, captor.getValue().getUserId());
        assertEquals(WORD_ID, captor.getValue().getWordId());
        assertTrue(captor.getValue().getId().startsWith("LIK-"));
        verify(mockLikeStore, never()).deleteLike(anyString(), anyString());
    }

    @Test
    public void addLike_alreadyLiked_keepsTheLikeAndStoresNothing() {
        when(mockLikeStore.getLike(USER_ID, WORD_ID)).thenReturn(theLike);

        likeLogic.addLike(USER_ID, WORD_ID);

        verify(mockLikeStore, never()).createLike(any(Like.class));
        verify(mockLikeStore, never()).deleteLike(anyString(), anyString());
    }

    @Test
    public void addLike_calledTwice_secondCallDoesNotUnlike() {
        when(mockLikeStore.getLike(USER_ID, WORD_ID)).thenReturn(null).thenReturn(theLike);

        likeLogic.addLike(USER_ID, WORD_ID);
        likeLogic.addLike(USER_ID, WORD_ID);

        verify(mockLikeStore, times(1)).createLike(any(Like.class));
        verify(mockLikeStore, never()).deleteLike(anyString(), anyString());
    }

    @Test
    public void addLike_twoRequestsAtTheSameTime_storesOnlyOneLike() throws InterruptedException {
        final SlowInMemoryLikeStore store = new SlowInMemoryLikeStore();
        final LikeLogic logic = new LikeLogic(store, mockWordStore);

        likeAtTheSameTime(logic, WORD_ID, WORD_ID);

        assertEquals(1, store.likes.size());
    }

    /* The word must exist */

    @Test
    public void addLike_noActiveWordWithThatId_throwsAndStoresNothing() {
        when(mockWordStore.getById(WORD_ID)).thenReturn(null);

        try {
            likeLogic.addLike(USER_ID, WORD_ID);
            fail("Expected EntityDoesNotExist");
        } catch (EntityDoesNotExist expected) {
            // expected
        }

        verify(mockLikeStore, never()).createLike(any(Like.class));
    }

    /* The limit of likes per user */

    @Test
    public void addLike_oneBelowTheLimit_storesTheLike() {
        when(mockLikeStore.getLike(USER_ID, WORD_ID)).thenReturn(null);
        when(mockLikeStore.countLikesOfUser(USER_ID)).thenReturn((long) LIMIT - 1);

        likeLogic.addLike(USER_ID, WORD_ID);

        verify(mockLikeStore, times(1)).createLike(any(Like.class));
    }

    @Test
    public void addLike_atTheLimit_throwsLikeLimitReachedAndStoresNothing() {
        when(mockLikeStore.getLike(USER_ID, WORD_ID)).thenReturn(null);
        when(mockLikeStore.countLikesOfUser(USER_ID)).thenReturn((long) LIMIT);

        try {
            likeLogic.addLike(USER_ID, WORD_ID);
            fail("Expected LikeLimitReached");
        } catch (LikeLimitReached expected) {
            assertEquals(LIMIT, expected.getLimit());
        }

        verify(mockLikeStore, never()).createLike(any(Like.class));
    }

    @Test
    public void addLike_alreadyLikedWordAtTheLimit_isStillANoOp() {
        when(mockLikeStore.getLike(USER_ID, WORD_ID)).thenReturn(theLike);
        when(mockLikeStore.countLikesOfUser(USER_ID)).thenReturn((long) LIMIT);

        likeLogic.addLike(USER_ID, WORD_ID); // must not throw

        verify(mockLikeStore, never()).createLike(any(Like.class));
        verify(mockLikeStore, never()).deleteLike(anyString(), anyString());
    }

    @Test
    public void addLike_atTheLimit_worksAgainAfterAnUnlike() {
        final SlowInMemoryLikeStore store = new SlowInMemoryLikeStore(0);
        final LikeLogic logic = new LikeLogic(store, mockWordStore);
        for (int i = 0; i < LIMIT; i++) {
            logic.addLike(USER_ID, "WD-filler-" + i);
        }
        try {
            logic.addLike(USER_ID, WORD_ID);
            fail("Expected LikeLimitReached");
        } catch (LikeLimitReached expected) {
            // expected
        }

        logic.removeLike(USER_ID, "WD-filler-0");
        logic.addLike(USER_ID, WORD_ID);

        assertEquals(LIMIT, store.countLikesOfUser(USER_ID));
        assertNotNull(store.getLike(USER_ID, WORD_ID));
    }

    @Test
    public void addLike_limitIsPerUser_anotherUsersLikesDoNotCount() {
        final SlowInMemoryLikeStore store = new SlowInMemoryLikeStore(0);
        final LikeLogic logic = new LikeLogic(store, mockWordStore);
        for (int i = 0; i < LIMIT; i++) {
            logic.addLike("USR-someone-else", "WD-filler-" + i);
        }

        logic.addLike(USER_ID, WORD_ID);

        assertNotNull(store.getLike(USER_ID, WORD_ID));
    }

    @Test
    public void addLike_twoDifferentWordsAtTheSameTimeOneBelowTheLimit_onlyOneIsStored() throws InterruptedException {
        final SlowInMemoryLikeStore store = new SlowInMemoryLikeStore();
        for (int i = 0; i < LIMIT - 1; i++) {
            store.createLike(Like.builder().id("LIK-" + i).userId(USER_ID).wordId("WD-filler-" + i).build());
        }
        final LikeLogic logic = new LikeLogic(store, mockWordStore);

        final int refused = likeAtTheSameTime(logic, WORD_ID, OTHER_WORD_ID);

        assertEquals(LIMIT, store.countLikesOfUser(USER_ID));
        assertEquals(1, refused);
    }

    /* Starts one request per word id at the same moment; returns how many were refused for the limit. */
    private static int likeAtTheSameTime(final LikeLogic logic, final String... wordIds) throws InterruptedException {
        final CountDownLatch start = new CountDownLatch(1);
        final AtomicInteger refused = new AtomicInteger();
        final List<Thread> threads = new ArrayList<>();
        for (final String wordId : wordIds) {
            final Thread thread = new Thread(() -> {
                try {
                    start.await();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
                try {
                    logic.addLike(USER_ID, wordId);
                } catch (LikeLimitReached ex) {
                    refused.incrementAndGet();
                }
            });
            threads.add(thread);
            thread.start();
        }
        start.countDown();
        for (final Thread thread : threads) {
            thread.join(TimeUnit.SECONDS.toMillis(10));
        }
        return refused.get();
    }

    @Test
    public void removeLike_liked_deletesTheLike() {
        when(mockLikeStore.getLike(USER_ID, WORD_ID)).thenReturn(theLike);

        likeLogic.removeLike(USER_ID, WORD_ID);

        verify(mockLikeStore, times(1)).deleteLike(USER_ID, WORD_ID);
        verify(mockLikeStore, never()).createLike(any(Like.class));
    }

    @Test
    public void removeLike_notLiked_doesNothing() {
        when(mockLikeStore.getLike(USER_ID, WORD_ID)).thenReturn(null);

        likeLogic.removeLike(USER_ID, WORD_ID);

        verify(mockLikeStore, never()).deleteLike(anyString(), anyString());
        verify(mockLikeStore, never()).createLike(any(Like.class));
    }

    @Test
    public void getLikedWordIds_returnsWhatTheStoreHas() {
        when(mockLikeStore.getLikedWordIds(USER_ID)).thenReturn(Arrays.asList("WD-1", "WD-2"));

        assertEquals(Arrays.asList("WD-1", "WD-2"), likeLogic.getLikedWordIds(USER_ID));
    }

    @Test
    public void getLikeCount_returnsWhatTheStoreCounts() {
        when(mockLikeStore.countLikes(WORD_ID)).thenReturn(3L);

        assertEquals(3L, likeLogic.getLikeCount(WORD_ID));
    }

    /* The liked-words page */

    private static List<String> ids(final LikedWords likedWords) {
        return likedWords.getWords().stream().map(LikedWord::getId).collect(Collectors.toList());
    }

    @Test
    public void getLikedWords_keepsTheOrderOfTheLikesNotOfTheWordQuery() {
        when(mockLikeStore.getLikedWordIds(USER_ID)).thenReturn(Arrays.asList("WD-3", "WD-1", "WD-2"));
        when(mockWordStore.getByIds(any())).thenReturn(Arrays.asList(
            word("WD-1", "এক"), word("WD-2", "দুই"), word("WD-3", "তিন")));

        final LikedWords likedWords = likeLogic.getLikedWords(USER_ID);

        assertEquals(Arrays.asList("WD-3", "WD-1", "WD-2"), ids(likedWords));
        assertEquals("তিন", likedWords.getWords().get(0).getSpelling());
    }

    @Test
    @SuppressWarnings("unchecked")
    public void getLikedWords_readsAllWordsWithOneQuery() {
        when(mockLikeStore.getLikedWordIds(USER_ID)).thenReturn(Arrays.asList("WD-1", "WD-2", "WD-3"));
        when(mockWordStore.getByIds(any())).thenReturn(Arrays.asList(
            word("WD-1", "এক"), word("WD-2", "দুই"), word("WD-3", "তিন")));

        likeLogic.getLikedWords(USER_ID);

        final ArgumentCaptor<Collection<String>> asked = ArgumentCaptor.forClass(Collection.class);
        verify(mockWordStore, times(1)).getByIds(asked.capture());
        assertEquals(Arrays.asList("WD-1", "WD-2", "WD-3"), new ArrayList<>(asked.getValue()));
        verify(mockWordStore, never()).getById(anyString());
        verify(mockWordStore, never()).getBySpelling(anyString());
    }

    @Test
    public void getLikedWords_likeWhoseWordIsGone_isLeftOutButStillCounted() {
        when(mockLikeStore.getLikedWordIds(USER_ID)).thenReturn(Arrays.asList("WD-1", "WD-gone", "WD-2"));
        when(mockWordStore.getByIds(any())).thenReturn(Arrays.asList(word("WD-1", "এক"), word("WD-2", "দুই")));

        final LikedWords likedWords = likeLogic.getLikedWords(USER_ID);

        assertEquals(Arrays.asList("WD-1", "WD-2"), ids(likedWords));
        assertEquals(3, likedWords.getCount());
    }

    @Test
    public void getLikedWords_sameLikeStoredTwice_wordIsShownOnce() {
        when(mockLikeStore.getLikedWordIds(USER_ID)).thenReturn(Arrays.asList("WD-1", "WD-2", "WD-1"));
        when(mockWordStore.getByIds(any())).thenReturn(Arrays.asList(word("WD-1", "এক"), word("WD-2", "দুই")));

        assertEquals(Arrays.asList("WD-1", "WD-2"), ids(likeLogic.getLikedWords(USER_ID)));
    }

    @Test
    public void getLikedWords_noLikes_returnsNoWordsAndAsksForNone() {
        when(mockLikeStore.getLikedWordIds(USER_ID)).thenReturn(Collections.emptyList());

        final LikedWords likedWords = likeLogic.getLikedWords(USER_ID);

        assertTrue(likedWords.getWords().isEmpty());
        assertEquals(0, likedWords.getCount());
        verify(mockWordStore, never()).getByIds(any());
    }

    @Test
    public void getLikedWords_tellsTheLimitAndTheNumberOfLikes() {
        when(mockLikeStore.getLikedWordIds(USER_ID)).thenReturn(Arrays.asList("WD-1", "WD-2"));
        when(mockWordStore.getByIds(any())).thenReturn(Arrays.asList(word("WD-1", "এক"), word("WD-2", "দুই")));

        final LikedWords likedWords = likeLogic.getLikedWords(USER_ID);

        assertEquals(LIMIT, likedWords.getLimit());
        assertEquals(2, likedWords.getCount());
    }

    @Test
    public void getLikedWords_givesTheTextAndPartOfSpeechOfOneMeaning() {
        when(mockLikeStore.getLikedWordIds(USER_ID)).thenReturn(Collections.singletonList("WD-1"));
        when(mockWordStore.getByIds(any())).thenReturn(Collections.singletonList(
            word("WD-1", "জল", meaning("MNG-1", "পানি", "বিশেষ্য"))));

        final LikedWord likedWord = likeLogic.getLikedWords(USER_ID).getWords().get(0);

        assertEquals("WD-1", likedWord.getId());
        assertEquals("জল", likedWord.getSpelling());
        assertEquals("পানি", likedWord.getMeaning());
        assertEquals("বিশেষ্য", likedWord.getPartOfSpeech());
    }

    @Test
    public void getLikedWords_meaningsWithoutText_arePassedOver() {
        final Word word = Word.builder().id("WD-1").spelling("জল").meanings(new HashMap<>()).build();
        // Many empty meanings around the one with a text, so the result does not hang on map order
        for (int i = 0; i < 20; i++) {
            word.putMeaning(meaning("MNG-empty-" + i, i % 2 == 0 ? null : "  ", "অব্যয়"));
        }
        word.putMeaning(meaning("MNG-real", "পানি", "বিশেষ্য"));
        when(mockLikeStore.getLikedWordIds(USER_ID)).thenReturn(Collections.singletonList("WD-1"));
        when(mockWordStore.getByIds(any())).thenReturn(Collections.singletonList(word));

        final LikedWord likedWord = likeLogic.getLikedWords(USER_ID).getWords().get(0);

        assertEquals("পানি", likedWord.getMeaning());
        assertEquals("বিশেষ্য", likedWord.getPartOfSpeech());
    }

    @Test
    public void getLikedWords_wordWithoutMeanings_isListedWithNoMeaning() {
        when(mockLikeStore.getLikedWordIds(USER_ID)).thenReturn(Collections.singletonList("WD-1"));
        when(mockWordStore.getByIds(any())).thenReturn(Collections.singletonList(word("WD-1", "জল")));

        final LikedWord likedWord = likeLogic.getLikedWords(USER_ID).getWords().get(0);

        assertEquals("জল", likedWord.getSpelling());
        assertNull(likedWord.getMeaning());
        assertNull(likedWord.getPartOfSpeech());
    }

    /**
     * A store in memory. With a delay its lookups are slow enough that two unguarded requests
     * would both find no like and both count the same number of likes.
     */
    private static class SlowInMemoryLikeStore implements LikeStore {

        final List<Like> likes = new CopyOnWriteArrayList<>();
        private final long delayMs;

        SlowInMemoryLikeStore() {
            this(200);
        }

        SlowInMemoryLikeStore(final long delayMs) {
            this.delayMs = delayMs;
        }

        private void beSlow() {
            if (delayMs == 0) {
                return;
            }
            try {
                Thread.sleep(delayMs);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }

        @Override
        public Like getLike(final String userId, final String wordId) {
            final Like found = likes.stream()
                .filter(like -> like.getUserId().equals(userId) && like.getWordId().equals(wordId))
                .findFirst()
                .orElse(null);
            beSlow();
            return found;
        }

        @Override
        public Like createLike(final Like like) {
            likes.add(like);
            return like;
        }

        @Override
        public void deleteLike(final String userId, final String wordId) {
            likes.removeIf(like -> like.getUserId().equals(userId) && like.getWordId().equals(wordId));
        }

        @Override
        public List<String> getLikedWordIds(final String userId) {
            return new ArrayList<>();
        }

        @Override
        public long countLikesOfUser(final String userId) {
            final long count = likes.stream().filter(like -> like.getUserId().equals(userId)).count();
            beSlow();
            return count;
        }

        @Override
        public long countLikes(final String wordId) {
            return likes.size();
        }
    }
}
