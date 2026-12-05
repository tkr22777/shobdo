package testattempt.objects;

import common.objects.MongoEntity;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import utilities.JsonUtil;

import java.util.LinkedHashMap;

/**
 * One player taking one stored test. Times are epoch milliseconds. `state` is the game's
 * lifecycle; `status` (from MongoEntity) is only the soft delete.
 * Every getter becomes a stored field, so keep derived values out of this class.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = false)
public class Attempt extends MongoEntity {

    private String id;
    private String testId;
    /** null for a visitor. */
    private String userId;
    private AttemptState state;
    private long startedAt;
    private long expiresAt;
    /** null while in progress. */
    private Long finishedAt;
    private int questionCount;
    /** question id → the answer given, in the order given. */
    private LinkedHashMap<String, AttemptAnswer> answers;
    private AttemptScore score;

    @Override
    public String toString() {
        return JsonUtil.objectToJString(this);
    }
}
