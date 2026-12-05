package wordtest.stores;

import com.mongodb.BasicDBObject;
import com.mongodb.client.MongoCollection;
import common.objects.EntityStatus;
import org.bson.Document;
import utilities.Constants;
import utilities.ShobdoLogger;
import wordtest.objects.StoredTest;
import wordtest.objects.TestSummary;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class TestStoreMongoImpl implements TestStore {

    private static final ShobdoLogger log = new ShobdoLogger(TestStoreMongoImpl.class);

    private final MongoCollection<Document> testsCollection;

    public TestStoreMongoImpl(final MongoCollection<Document> testsCollection) {
        this.testsCollection = testsCollection;
    }

    @Override
    public StoredTest create(final StoredTest test) {
        testsCollection.insertOne(test.toDocument());
        log.debug("create test id:" + test.getId());
        return test;
    }

    @Override
    public StoredTest getById(final String id) {
        final Document doc = testsCollection.find(StoredTest.getActiveObjectQueryForId(id)).first();
        return doc == null ? null : StoredTest.fromBsonDoc(doc);
    }

    @Override
    public StoredTest getByIdAnyStatus(final String id) {
        final Document doc = testsCollection.find(new BasicDBObject(Constants.MONGO_DOC_KEY_ID, id)).first();
        return doc == null ? null : StoredTest.fromBsonDoc(doc);
    }

    @Override
    public StoredTest update(final StoredTest test) {
        testsCollection.replaceOne(StoredTest.getActiveObjectQueryForId(test.getId()), test.toDocument());
        return test;
    }

    @Override
    public void delete(final String id) {
        testsCollection.updateOne(
            StoredTest.getActiveObjectQueryForId(id),
            new Document("$set", new Document(Constants.MONGO_DOC_KEY_STATUS, EntityStatus.DELETED.toString())));
        log.debug("delete (soft) test id:" + id);
    }

    @Override
    public List<TestSummary> list(final int limit) {
        final List<Document> pipeline = Arrays.asList(
            new Document("$match", new Document(Constants.MONGO_DOC_KEY_STATUS, EntityStatus.ACTIVE.toString())),
            new Document("$sort", new Document("createdAt", -1).append(Constants.MONGO_DOC_KEY_ID, 1)),
            new Document("$limit", limit),
            new Document("$project", new Document("_id", 0)
                .append("id", 1)
                .append("createdAt", 1)
                .append("questionCount", new Document("$size", "$questions"))));
        final List<TestSummary> summaries = new ArrayList<>();
        for (final Document doc : testsCollection.aggregate(pipeline)) {
            summaries.add(new TestSummary(
                doc.getString("id"),
                ((Number) doc.get("createdAt")).longValue(),
                ((Number) doc.get("questionCount")).intValue()));
        }
        return summaries;
    }

    @Override
    public long countActive() {
        return testsCollection.countDocuments(StoredTest.getActiveObjectQuery());
    }

    @Override
    public StoredTest getRandom() {
        final List<Document> pipeline = Arrays.asList(
            new Document("$match", new Document(Constants.MONGO_DOC_KEY_STATUS, EntityStatus.ACTIVE.toString())),
            new Document("$sample", new Document("size", 1)));
        final Document doc = testsCollection.aggregate(pipeline).first();
        return doc == null ? null : StoredTest.fromBsonDoc(doc);
    }
}
