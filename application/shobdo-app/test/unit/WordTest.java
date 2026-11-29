package unit;

import org.bson.Document;
import org.junit.Test;
import word.objects.Word;

import static org.junit.Assert.assertEquals;

public class WordTest {

    /** Documents written while inflections were supported must still load. */
    @Test
    public void fromBsonDoc_legacyInflectionsField_isIgnored() {
        final Document doc = new Document("id", "WD-test")
            .append("spelling", "আলোচনা")
            .append("status", "ACTIVE")
            .append("inflections", java.util.Arrays.asList(
                new Document("spelling", "আলোচনায়").append("type", "অধিকরণ")));

        final Word word = Word.fromBsonDoc(doc);

        assertEquals("আলোচনা", word.getSpelling());
    }
}
