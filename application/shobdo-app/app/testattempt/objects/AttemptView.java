package testattempt.objects;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Value;
import wordtest.objects.StoredTest;
import wordtest.objects.TestQuestion;

import java.util.ArrayList;
import java.util.List;

/** An attempt as its player sees it; `questions` is left out of the list of previous attempts. */
@Value
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AttemptView {

    String id;
    String testId;
    AttemptState state;
    long serverNow;
    long startedAt;
    long expiresAt;
    Long finishedAt;
    long secondsLeft;
    AttemptScore score;
    List<QuestionView> questions;

    /** Without questions: one row of the history. */
    public static AttemptView summary(final Attempt attempt, final long now) {
        return of(attempt, null, now);
    }

    public static AttemptView full(final Attempt attempt, final StoredTest test, final long now) {
        final List<QuestionView> questions = new ArrayList<>();
        for (final TestQuestion question : test.getQuestions()) {
            questions.add(QuestionView.of(question, attempt.getAnswers().get(question.getId())));
        }
        return of(attempt, questions, now);
    }

    /** Whole seconds until the end; 0 once the attempt is finished or its time has passed. */
    public static long secondsLeft(final Attempt attempt, final long now) {
        if (attempt.getState() == AttemptState.FINISHED) {
            return 0;
        }
        return Math.max(0, (attempt.getExpiresAt() - now) / 1000);
    }

    private static AttemptView of(final Attempt attempt, final List<QuestionView> questions, final long now) {
        return new AttemptView(attempt.getId(), attempt.getTestId(), attempt.getState(), now,
            attempt.getStartedAt(), attempt.getExpiresAt(), attempt.getFinishedAt(),
            secondsLeft(attempt, now), attempt.getScore(), questions);
    }
}
