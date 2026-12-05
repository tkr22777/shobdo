package wordtest.objects;

import lombok.Value;

/** What the list of stored tests shows: no questions, no answers. */
@Value
public class TestSummary {

    String id;
    long createdAt;
    int questionCount;
}
