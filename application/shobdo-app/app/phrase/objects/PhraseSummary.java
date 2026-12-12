package phrase.objects;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** A phrase in a list (search, phrases with a word): enough to show it and open it. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PhraseSummary {
    private String id;
    private String text;
    private PhraseKind kind;
    /** The first meaning; empty if there is none. */
    private String meaning;

    public static PhraseSummary of(final Phrase phrase) {
        final String first = phrase.getMeanings() == null || phrase.getMeanings().isEmpty()
            ? "" : phrase.getMeanings().get(0).getText();
        return new PhraseSummary(phrase.getId(), phrase.getText(), phrase.getKind(), first);
    }
}
