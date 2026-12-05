package like.objects;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/** What the liked-words page needs in one answer. */
@Value
@Builder
public class LikedWords {
    /** Likes one user may have. */
    private int limit;
    /** Likes the user has now; this is what the limit is checked against. */
    private int count;
    /** The liked words that still exist, newest like first. */
    private List<LikedWord> words;
}
