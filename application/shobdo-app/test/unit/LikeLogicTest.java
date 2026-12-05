package unit;

import like.LikeLogic;
import like.objects.Like;
import like.stores.LikeStore;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class LikeLogicTest {

    private static final String USER_ID = "USR-test-user";
    private static final String WORD_ID = "WD-test-word";

    private LikeLogic likeLogic;
    private LikeStore mockLikeStore;
    private Like theLike;

    @Before
    public void setup() {
        mockLikeStore = mock(LikeStore.class);
        likeLogic = new LikeLogic(mockLikeStore);
        theLike = Like.builder().id("LIK-test-like").userId(USER_ID).wordId(WORD_ID).build();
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
        final LikeLogic logic = new LikeLogic(store);
        final CountDownLatch start = new CountDownLatch(1);
        final List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            final Thread thread = new Thread(() -> {
                try {
                    start.await();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
                logic.addLike(USER_ID, WORD_ID);
            });
            threads.add(thread);
            thread.start();
        }
        start.countDown();
        for (final Thread thread : threads) {
            thread.join(TimeUnit.SECONDS.toMillis(5));
        }

        assertEquals(1, store.likes.size());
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

    /** A store whose lookup is slow enough that two unguarded requests would both find no like. */
    private static class SlowInMemoryLikeStore implements LikeStore {

        final List<Like> likes = new CopyOnWriteArrayList<>();

        @Override
        public Like getLike(final String userId, final String wordId) {
            final Like found = likes.stream()
                .filter(like -> like.getUserId().equals(userId) && like.getWordId().equals(wordId))
                .findFirst()
                .orElse(null);
            try {
                Thread.sleep(200);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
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
        public long countLikes(final String wordId) {
            return likes.size();
        }
    }
}
