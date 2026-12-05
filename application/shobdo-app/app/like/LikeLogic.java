package like;

import com.google.common.util.concurrent.Striped;
import like.objects.Like;
import like.stores.LikeStore;
import utilities.ShobdoLogger;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.locks.Lock;

public class LikeLogic {

    private static final String PREFIX_LIKE_ID = "LIK";
    private static final ShobdoLogger log = new ShobdoLogger(LikeLogic.class);
    private static final Striped<Lock> LOCKS = Striped.lock(64);

    private final LikeStore likeStore;

    public LikeLogic(final LikeStore likeStore) {
        this.likeStore = likeStore;
    }

    /**
     * Makes sure the user likes the word. Calling it again changes nothing, so a repeated
     * request (double click, a second tab, a client with stale state) never removes the like.
     * The lock keeps two simultaneous requests from both storing a like.
     */
    public void addLike(final String userId, final String wordId) {
        final Lock lock = LOCKS.get(userId + "|" + wordId);
        lock.lock();
        try {
            if (likeStore.getLike(userId, wordId) != null) {
                return;
            }
            final String likeId = String.format("%s-%s", PREFIX_LIKE_ID, UUID.randomUUID());
            final Like like = Like.builder()
                .id(likeId)
                .userId(userId)
                .wordId(wordId)
                .build();
            likeStore.createLike(like);
            log.debug("addLike created like id:" + likeId);
        } finally {
            lock.unlock();
        }
    }

    public void removeLike(final String userId, final String wordId) {
        final Like existing = likeStore.getLike(userId, wordId);
        if (existing != null) {
            likeStore.deleteLike(userId, wordId);
            log.debug("removeLike userId:" + userId + " wordId:" + wordId);
        }
    }

    public List<String> getLikedWordIds(final String userId) {
        return likeStore.getLikedWordIds(userId);
    }

    public long getLikeCount(final String wordId) {
        return likeStore.countLikes(wordId);
    }
}
