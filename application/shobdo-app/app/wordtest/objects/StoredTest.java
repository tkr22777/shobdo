package wordtest.objects;

import common.objects.MongoEntity;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import org.bson.Document;
import utilities.JsonUtil;

import java.util.List;

/** A pre-generated test: its questions with their correct answers. Never sent to a player as is. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = false)
public class StoredTest extends MongoEntity {

    private String id;
    /** Epoch milliseconds. */
    private long createdAt;
    private List<TestQuestion> questions;

    public static StoredTest fromBsonDoc(final Document doc) {
        doc.remove("_id");
        return (StoredTest) JsonUtil.jStringToObject(doc.toJson(), StoredTest.class);
    }

    @Override
    public String toString() {
        return JsonUtil.objectToJString(this);
    }
}
