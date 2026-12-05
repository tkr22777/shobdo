package testattempt.objects;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** The one answer given to a question. Whether it was right is fixed when it is given. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AttemptAnswer {

    private String optionId;
    private boolean correct;
    /** Epoch milliseconds. */
    private long answeredAt;
}
