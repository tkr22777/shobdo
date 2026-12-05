package wordtest.objects;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** A word, the meanings to choose from, and which of them is right. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TestQuestion {

    private String id;
    private String wordId;
    private String spelling;
    private List<TestOption> options;
    private String correctOptionId;
}
