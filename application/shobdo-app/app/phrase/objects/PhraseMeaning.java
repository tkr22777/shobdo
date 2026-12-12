package phrase.objects;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** One meaning of a phrase, with the collection it was taken from. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PhraseMeaning {
    private String text;
    /** Name of the source collection, e.g. "bn.wiktionary"; empty when written here. */
    private String source;
}
