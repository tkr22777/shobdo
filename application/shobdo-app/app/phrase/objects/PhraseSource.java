package phrase.objects;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** A collection the phrase was found in, kept for credit (most are CC BY-SA). */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PhraseSource {
    private String name;
    private String url;
    private String license;
}
