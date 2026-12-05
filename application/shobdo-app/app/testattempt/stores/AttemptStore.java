package testattempt.stores;

import testattempt.objects.Attempt;

import java.util.List;

public interface AttemptStore {
    Attempt create(Attempt attempt);
    /** The ACTIVE attempt, or null. */
    Attempt getById(String id);
    Attempt update(Attempt attempt);
    void delete(String id);
    /** The user's ACTIVE attempts, newest first. */
    List<Attempt> listByUser(String userId, int limit);
}
