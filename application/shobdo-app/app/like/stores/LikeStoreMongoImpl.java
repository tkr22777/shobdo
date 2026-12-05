package like.stores;

import com.mongodb.BasicDBObject;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoCursor;
import com.mongodb.client.model.Indexes;
import com.mongodb.client.model.Projections;
import com.mongodb.client.model.Sorts;
import common.objects.EntityStatus;
import like.objects.Like;
import org.bson.Document;
import utilities.Constants;
import utilities.ShobdoLogger;

import java.util.ArrayList;
import java.util.List;

public class LikeStoreMongoImpl implements LikeStore {

    private final MongoCollection<Document> likesCollection;
    private static final ShobdoLogger log = new ShobdoLogger(LikeStoreMongoImpl.class);

    private static final String KEY_USER_ID = "userId";
    private static final String KEY_WORD_ID = "wordId";
    /* Mongo's own document id: set when the like is stored and growing with time, so it gives the order of liking */
    private static final String KEY_MONGO_ID = "_id";

    public LikeStoreMongoImpl(final MongoCollection<Document> likesCollection) {
        this.likesCollection = likesCollection;
        ensureIndexes();
    }

    /**
     * One index for "likes of a user", one for "likes of a word". Neither is unique: unliking is a
     * soft delete, so the same user and word can be in several DELETED documents.
     */
    private void ensureIndexes() {
        try {
            likesCollection.createIndex(Indexes.ascending(KEY_USER_ID, Constants.MONGO_DOC_KEY_STATUS));
        } catch (Exception ex) {
            log.error("@LS001 Failed to create the user index on Likes: " + ex.getMessage());
        }
        try {
            likesCollection.createIndex(Indexes.ascending(KEY_WORD_ID, Constants.MONGO_DOC_KEY_STATUS));
        } catch (Exception ex) {
            log.error("@LS002 Failed to create the word index on Likes: " + ex.getMessage());
        }
    }

    @Override
    public Like getLike(final String userId, final String wordId) {
        final BasicDBObject query = Like.getActiveObjectQuery();
        query.put("userId", userId);
        query.put("wordId", wordId);
        final Document doc = likesCollection.find(query).first();
        log.debug("getLike userId:" + userId + " wordId:" + wordId + " result:" + doc);
        return doc == null ? null : Like.fromBsonDoc(doc);
    }

    @Override
    public Like createLike(final Like like) {
        likesCollection.insertOne(like.toDocument());
        log.debug("createLike id:" + like.getId());
        return like;
    }

    @Override
    public void deleteLike(final String userId, final String wordId) {
        final BasicDBObject query = Like.getActiveObjectQuery();
        query.put("userId", userId);
        query.put("wordId", wordId);
        final Document update = new Document("$set",
            new Document(Constants.MONGO_DOC_KEY_STATUS, EntityStatus.DELETED.toString()));
        // updateMany: if the same like was ever stored twice, unliking removes every copy
        likesCollection.updateMany(query, update);
        log.debug("deleteLike (soft) userId:" + userId + " wordId:" + wordId);
    }

    @Override
    public List<String> getLikedWordIds(final String userId) {
        final BasicDBObject query = Like.getActiveObjectQuery();
        query.put("userId", userId);
        final MongoCursor<Document> cursor = likesCollection.find(query)
            .projection(Projections.include(KEY_WORD_ID))
            .sort(Sorts.descending(KEY_MONGO_ID))
            .iterator();
        final List<String> wordIds = new ArrayList<>();
        while (cursor.hasNext()) {
            final Document doc = cursor.next();
            if (doc.containsKey("wordId")) {
                wordIds.add(doc.getString("wordId"));
            }
        }
        log.debug("getLikedWordIds userId:" + userId + " count:" + wordIds.size());
        return wordIds;
    }

    @Override
    public long countLikesOfUser(final String userId) {
        final BasicDBObject query = Like.getActiveObjectQuery();
        query.put(KEY_USER_ID, userId);
        return likesCollection.countDocuments(query);
    }

    @Override
    public long countLikes(final String wordId) {
        final BasicDBObject query = Like.getActiveObjectQuery();
        query.put("wordId", wordId);
        return likesCollection.countDocuments(query);
    }
}
