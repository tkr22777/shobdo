package phrase.stores;

import com.mongodb.BasicDBObject;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Projections;
import common.objects.EntityStatus;
import org.bson.Document;
import org.bson.conversions.Bson;
import phrase.objects.Phrase;
import phrase.objects.PhraseKind;
import utilities.Constants;
import utilities.ShobdoLogger;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/** Collection Phrases. Its schema and indexes are in data/mongodump/create-indexes.js. */
public class PhraseStoreMongoImpl implements PhraseStore {

    private static final ShobdoLogger log = new ShobdoLogger(PhraseStoreMongoImpl.class);

    static final String KEY_TEXT = "text";
    static final String KEY_KIND = "kind";
    static final String KEY_WORDS = "words";
    static final String KEY_MEANINGS = "meanings";

    /* lists need only these; the first meaning is enough for a summary */
    private static final Bson LIST_FIELDS = Projections.fields(
        Projections.include(Constants.MONGO_DOC_KEY_ID, KEY_TEXT, KEY_KIND, Constants.MONGO_DOC_KEY_STATUS),
        Projections.slice(KEY_MEANINGS, 1));

    private final MongoCollection<Document> phrases;

    public PhraseStoreMongoImpl(final MongoCollection<Document> phrases) {
        this.phrases = phrases;
    }

    @Override
    public Phrase create(final Phrase phrase) {
        phrases.insertOne(phrase.toDocument());
        log.debug("create phrase id:" + phrase.getId());
        return phrase;
    }

    @Override
    public Phrase getById(final String id) {
        final Document doc = phrases.find(Phrase.getActiveObjectQueryForId(id)).first();
        return doc == null ? null : Phrase.fromBsonDoc(doc);
    }

    @Override
    public Phrase getByText(final String text) {
        final BasicDBObject query = Phrase.getActiveObjectQuery();
        query.put(KEY_TEXT, text);
        final Document doc = phrases.find(query).first();
        return doc == null ? null : Phrase.fromBsonDoc(doc);
    }

    @Override
    public Phrase update(final Phrase phrase) {
        phrases.replaceOne(Phrase.getActiveObjectQueryForId(phrase.getId()), phrase.toDocument());
        return phrase;
    }

    @Override
    public void delete(final String id) {
        phrases.updateOne(Phrase.getActiveObjectQueryForId(id),
            new Document("$set", new Document(Constants.MONGO_DOC_KEY_STATUS, EntityStatus.DELETED.toString())));
        log.debug("delete (soft) phrase id:" + id);
    }

    @Override
    public List<Phrase> searchByPrefix(final String prefix, final PhraseKind kind, final int limit) {
        // quoted: characters like ( or * in what the user typed are text, not regex syntax
        final Pattern startsWith = Pattern.compile("^" + Pattern.quote(prefix));
        final BasicDBObject query = activeOfKind(kind);
        query.put("$or", Arrays.asList(new Document(KEY_TEXT, startsWith), new Document(KEY_WORDS, startsWith)));
        return list(query, limit);
    }

    @Override
    public List<Phrase> withWord(final String word, final PhraseKind kind, final int limit) {
        final BasicDBObject query = activeOfKind(kind);
        query.put(KEY_WORDS, word);
        return list(query, limit);
    }

    @Override
    public long count(final PhraseKind kind) {
        return phrases.countDocuments(activeOfKind(kind));
    }

    @Override
    public Phrase getAtIndex(final PhraseKind kind, final int index) {
        // text order: stable from day to day, and served by the status_kind_text index
        final Document doc = phrases.find(activeOfKind(kind)).sort(new Document(KEY_TEXT, 1)).skip(index).limit(1).first();
        return doc == null ? null : Phrase.fromBsonDoc(doc);
    }

    private static BasicDBObject activeOfKind(final PhraseKind kind) {
        final BasicDBObject query = Phrase.getActiveObjectQuery();
        if (kind != null) {
            query.put(KEY_KIND, kind.name());
        }
        return query;
    }

    private List<Phrase> list(final BasicDBObject query, final int limit) {
        final List<Phrase> result = new ArrayList<>();
        for (final Document doc : phrases.find(query).projection(LIST_FIELDS).limit(limit)) {
            result.add(Phrase.fromBsonDoc(doc));
        }
        return result;
    }
}
