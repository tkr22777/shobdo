package phrase.objects;

import common.objects.MongoEntity;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import org.bson.Document;
import utilities.JsonUtil;

import java.util.List;

/**
 * An idiom or a proverb (collection Phrases). The document shape is enforced by the $jsonSchema in
 * data/mongodump/create-indexes.js; keep the two in step.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = false)
public class Phrase extends MongoEntity {

    private String id;
    /** NFC, as shown; one ACTIVE phrase per text. */
    private String text;
    private PhraseKind kind;
    private List<PhraseMeaning> meanings;
    private String literalMeaning;
    private List<String> examples;
    /** Other spellings or forms of the same phrase. */
    private List<String> variants;
    /** The words of the text, set by the server; the index behind "phrases with this word". */
    private List<String> words;
    private List<PhraseSource> sources;

    public static Phrase fromBsonDoc(final Document doc) {
        doc.remove("_id");
        return (Phrase) JsonUtil.jStringToObject(doc.toJson(), Phrase.class);
    }

    @Override
    public String toString() {
        return JsonUtil.objectToJString(this);
    }
}
