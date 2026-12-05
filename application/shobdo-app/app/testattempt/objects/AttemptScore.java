package testattempt.objects;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Collection;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AttemptScore {

    private int correct;
    private int wrong;
    private int unanswered;
    private int total;

    /** The score of a test with `total` questions given the answers so far. */
    public static AttemptScore of(final Collection<AttemptAnswer> answers, final int total) {
        int correct = 0;
        for (final AttemptAnswer answer : answers) {
            if (answer.isCorrect()) {
                correct++;
            }
        }
        return new AttemptScore(correct, answers.size() - correct, total - answers.size(), total);
    }
}
