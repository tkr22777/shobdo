package testattempt.objects;

import lombok.Value;

/** What the player learns right after answering one question. */
@Value
public class AnswerResult {

    String questionId;
    String selectedOptionId;
    boolean correct;
    String correctOptionId;
    AttemptScore score;
    long secondsLeft;
    long serverNow;
}
