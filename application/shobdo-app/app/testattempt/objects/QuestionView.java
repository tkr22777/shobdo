package testattempt.objects;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Value;
import wordtest.objects.TestOption;
import wordtest.objects.TestQuestion;

import java.util.List;

/**
 * A question as a player sees it. The correct option is included only once the player has
 * answered the question; for an unanswered question it never leaves the server.
 */
@Value
@JsonInclude(JsonInclude.Include.NON_NULL)
public class QuestionView {

    String id;
    String wordId;
    String spelling;
    List<TestOption> options;
    String selectedOptionId;
    Boolean correct;
    String correctOptionId;

    public static QuestionView of(final TestQuestion question, final AttemptAnswer answer) {
        if (answer == null) {
            return new QuestionView(question.getId(), question.getWordId(), question.getSpelling(),
                question.getOptions(), null, null, null);
        }
        return new QuestionView(question.getId(), question.getWordId(), question.getSpelling(),
            question.getOptions(), answer.getOptionId(), answer.isCorrect(), question.getCorrectOptionId());
    }
}
