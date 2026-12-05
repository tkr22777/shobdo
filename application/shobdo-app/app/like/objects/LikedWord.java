package like.objects;

import lombok.Builder;
import lombok.Value;

/** A liked word as the liked-words page shows it: the spelling and one of its meanings. */
@Value
@Builder
public class LikedWord {
    private String id;
    private String spelling;
    private String meaning;
    private String partOfSpeech;
}
