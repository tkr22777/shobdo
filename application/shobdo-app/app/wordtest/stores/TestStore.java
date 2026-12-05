package wordtest.stores;

import wordtest.objects.StoredTest;
import wordtest.objects.TestSummary;

import java.util.List;

public interface TestStore {
    StoredTest create(StoredTest test);
    /** The ACTIVE test, or null. */
    StoredTest getById(String id);
    /** The test even when it was soft-deleted, or null: an attempt keeps pointing at its test. */
    StoredTest getByIdAnyStatus(String id);
    StoredTest update(StoredTest test);
    void delete(String id);
    /** ACTIVE tests, newest first. */
    List<TestSummary> list(int limit);
    long countActive();
    /** A random ACTIVE test, or null when there is none. */
    StoredTest getRandom();
}
