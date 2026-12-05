package like;

import com.google.common.util.concurrent.Striped;
import exceptions.EntityDoesNotExist;
import exceptions.LikeLimitReached;
import like.objects.Like;
import like.objects.LikedWord;
import like.objects.LikedWords;
import like.stores.LikeStore;
import utilities.Constants;
import utilities.ShobdoLogger;
import word.objects.Meaning;
import word.objects.Word;
import word.stores.WordStore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.locks.Lock;

public class LikeLogic {

    private static final String PREFIX_LIKE_ID = "LIK";
    private static final ShobdoLogger log = new ShobdoLogger(LikeLogic.class);
    /* One lock per user. It only holds inside this JVM: two backend instances could still go past the limit together. */
    private static final Striped<Lock> USER_LOCKS = Striped.lock(64);

    private final LikeStore likeStore;
    private final WordStore wordStore;

    public LikeLogic(final LikeStore likeStore, final WordStore wordStore) {
        this.likeStore = likeStore;
        this.wordStore = wordStore;
    }

    /**
     * Makes sure the user likes the word. Calling it again changes nothing, so a repeated
     * request (double click, a second tab, a client with stale state) never removes the like
     * and never counts against the limit.
     * The lock covers the checks and the insert, so of two simultaneous requests of one user
     * only one can store the same like or take the last free place.
     *
     * @throws EntityDoesNotExist if there is no ACTIVE word with this id
     * @throws LikeLimitReached   if the user already has Constants.MAX_LIKES_PER_USER likes
     */
    public void addLike(final String userId, final String wordId) {
        if (wordStore.getById(wordId) == null) {
            throw new EntityDoesNotExist(Constants.Messages.EntityNotFound(wordId));
        }
        final Lock lock = USER_LOCKS.get(userId);
        lock.lock();
        try {
            if (likeStore.getLike(userId, wordId) != null) {
                return;
            }
            if (likeStore.countLikesOfUser(userId) >= Constants.MAX_LIKES_PER_USER) {
                throw new LikeLimitReached(Constants.MAX_LIKES_PER_USER);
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

    /**
     * The user's liked words ready to show, newest like first, read with one query for the likes
     * and one for all the words. A like whose word no longer exists is left out of the words but
     * is still counted, because it still takes a place under the limit.
     */
    public LikedWords getLikedWords(final String userId) {
        final List<String> likedWordIds = likeStore.getLikedWordIds(userId);
        final Set<String> wordIds = new LinkedHashSet<>(likedWordIds); // a like stored twice is shown once

        final Map<String, Word> wordsById = new HashMap<>();
        if (!wordIds.isEmpty()) {
            for (final Word word : wordStore.getByIds(wordIds)) {
                wordsById.put(word.getId(), word);
            }
        }

        final List<LikedWord> words = new ArrayList<>();
        for (final String wordId : wordIds) {
            final Word word = wordsById.get(wordId);
            if (word != null) {
                words.add(toLikedWord(word));
            }
        }
        return LikedWords.builder()
            .limit(Constants.MAX_LIKES_PER_USER)
            .count(likedWordIds.size())
            .words(words)
            .build();
    }

    /* Shows the first meaning that has a text, in the order the word itself lists its meanings. */
    private static LikedWord toLikedWord(final Word word) {
        final LikedWord.LikedWordBuilder likedWord = LikedWord.builder()
            .id(word.getId())
            .spelling(word.getSpelling());
        if (word.getMeanings() != null) {
            for (final Meaning meaning : word.getMeanings().values()) {
                if (meaning != null && meaning.getText() != null && !meaning.getText().trim().isEmpty()) {
                    likedWord.meaning(meaning.getText()).partOfSpeech(meaning.getPartOfSpeech());
                    break;
                }
            }
        }
        return likedWord.build();
    }

    public long getLikeCount(final String wordId) {
        return likeStore.countLikes(wordId);
    }
}
