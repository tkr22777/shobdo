package testattempt.stores;

import com.mongodb.BasicDBObject;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.IndexOptions;
import common.objects.EntityStatus;
import org.bson.Document;
import testattempt.objects.Attempt;
import utilities.Constants;
import utilities.JsonUtil;
import utilities.ShobdoLogger;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.TimeUnit;

public class AttemptStoreMongoImpl implements AttemptStore {

    private static final ShobdoLogger log = new ShobdoLogger(AttemptStoreMongoImpl.class);

    /** A real date, only on a visitor's attempt: Mongo removes the document when it is reached. */
    static final String KEY_PURGE_AT = "purgeAt";

    private final MongoCollection<Document> attemptsCollection;

    public AttemptStoreMongoImpl(final MongoCollection<Document> attemptsCollection) {
        this.attemptsCollection = attemptsCollection;
        ensureIndexes();
    }

    @Override
    public Attempt create(final Attempt attempt) {
        attemptsCollection.insertOne(toDocument(attempt));
        log.debug("create attempt id:" + attempt.getId());
        return attempt;
    }

    @Override
    public Attempt getById(final String id) {
        final Document doc = attemptsCollection.find(Attempt.getActiveObjectQueryForId(id)).first();
        return doc == null ? null : fromDocument(doc);
    }

    @Override
    public Attempt update(final Attempt attempt) {
        // matches ACTIVE only, so a late write can never bring a deleted attempt back
        attemptsCollection.replaceOne(Attempt.getActiveObjectQueryForId(attempt.getId()), toDocument(attempt));
        return attempt;
    }

    @Override
    public void delete(final String id) {
        attemptsCollection.updateOne(
            Attempt.getActiveObjectQueryForId(id),
            new Document("$set", new Document(Constants.MONGO_DOC_KEY_STATUS, EntityStatus.DELETED.toString())));
        log.debug("delete (soft) attempt id:" + id);
    }

    @Override
    public List<Attempt> listByUser(final String userId, final int limit) {
        final BasicDBObject query = Attempt.getActiveObjectQuery();
        query.put("userId", userId);
        final List<Attempt> attempts = new ArrayList<>();
        for (final Document doc : attemptsCollection.find(query).sort(new Document("startedAt", -1)).limit(limit)) {
            attempts.add(fromDocument(doc));
        }
        return attempts;
    }

    /** The stored form: the attempt, plus the removal date when it belongs to a visitor. */
    public static Document toDocument(final Attempt attempt) {
        final Document doc = attempt.toDocument();
        if (attempt.getUserId() == null) {
            doc.put(KEY_PURGE_AT, new Date(
                attempt.getStartedAt() + TimeUnit.HOURS.toMillis(Constants.TEST_VISITOR_ATTEMPT_TTL_HOURS)));
        }
        return doc;
    }

    public static Attempt fromDocument(final Document doc) {
        doc.remove("_id");
        doc.remove(KEY_PURGE_AT);
        return (Attempt) JsonUtil.jStringToObject(doc.toJson(), Attempt.class);
    }

    /** Created at startup; a failure is logged and never stops the app. */
    private void ensureIndexes() {
        try {
            attemptsCollection.createIndex(new Document(Constants.MONGO_DOC_KEY_ID, 1));
            // the history of a user, newest first
            attemptsCollection.createIndex(new Document("userId", 1).append("startedAt", -1));
            // TTL: a document is removed once its purgeAt has passed; documents without it stay
            attemptsCollection.createIndex(
                new Document(KEY_PURGE_AT, 1),
                new IndexOptions().expireAfter(0L, TimeUnit.SECONDS));
        } catch (Exception e) {
            log.error("@TAS001 Failed to create indexes on the test attempts: " + e.getMessage());
        }
    }
}
