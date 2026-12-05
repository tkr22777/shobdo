package wordtest.objects;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** One of the meanings a question offers; `id` is its letter (A–D). */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TestOption {

    private String id;
    private String text;
}
