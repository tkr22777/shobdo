package like.stores;

import like.objects.Like;

import java.util.List;

public interface LikeStore {
    Like getLike(String userId, String wordId);
    Like createLike(Like like);
    void deleteLike(String userId, String wordId);
    /* word ids of the user's ACTIVE likes, newest like first */
    List<String> getLikedWordIds(String userId);
    /* number of the user's ACTIVE likes */
    long countLikesOfUser(String userId);
    long countLikes(String wordId);
}
