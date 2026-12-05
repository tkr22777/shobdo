package integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import common.stores.MongoStoreFactory;
import like.objects.Like;
import like.stores.LikeStoreMongoImpl;
import org.bson.Document;
import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import play.mvc.Http;
import play.mvc.Result;
import play.test.Helpers;
import play.test.WithApplication;
import utilities.Constants;
import utilities.JsonUtil;
import word.objects.Meaning;
import word.objects.Word;

import java.util.ArrayList;
import java.util.List;

import static play.test.Helpers.DELETE;
import static play.test.Helpers.GET;
import static play.test.Helpers.POST;
import static play.test.Helpers.contentAsString;

/** The like endpoints, with the signed-in user set on the fake request's session. */
public class LikeControllerTests extends WithApplication {

    private static final String USER_A = "USR-like-test-a";
    private static final String USER_B = "USR-like-test-b";
    private static final String WORD_ID = "WD-like-test-word";
    private static final String OTHER_WORD_ID = "WD-like-test-other-word";
    private static final String DELETED_WORD_ID = "WD-like-test-deleted-word";
    private static final String UNKNOWN_WORD_ID = "WD-like-test-no-such-word";
    private static final String FILLER_WORD_ID_PREFIX = "WD-like-test-filler-";
    private static final int LIMIT = Constants.MAX_LIKES_PER_USER;

    private final MongoCollection<Document> likes = MongoStoreFactory.getLikesCollection();
    private final MongoCollection<Document> words = MongoStoreFactory.getWordCollection();

    /* The words the tests like: two ACTIVE ones and a deleted one. UNKNOWN_WORD_ID is never stored. */
    @Before
    public void createTestWords() {
        removeTestData();
        final Word word = Word.builder().id(WORD_ID).spelling("পরীক্ষাশব্দ").build();
        word.putMeaning(Meaning.builder().id("MNG-like-test").text("পরীক্ষার অর্থ").partOfSpeech("বিশেষ্য").build());
        words.insertOne(word.toDocument());
        words.insertOne(Word.builder().id(OTHER_WORD_ID).spelling("অন্যপরীক্ষাশব্দ").build().toDocument());
        words.insertOne(Word.builder().id(DELETED_WORD_ID).spelling("মোছাপরীক্ষাশব্দ").build().toDeletedDocument());
    }

    /* Removes only what these tests stored, never the whole collection */
    @After
    public void removeTestData() {
        likes.deleteMany(Filters.in("userId", USER_A, USER_B));
        words.deleteMany(Filters.in("id", WORD_ID, OTHER_WORD_ID, DELETED_WORD_ID));
    }

    /* Stores likes without going through the API, the way likes of earlier days are in the database */
    private void storeLikes(final String userId, final int count) {
        final List<Document> documents = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            documents.add(storedLike(userId, FILLER_WORD_ID_PREFIX + i));
        }
        likes.insertMany(documents);
    }

    private static Document storedLike(final String userId, final String wordId) {
        return Like.builder().id("LIK-like-test-" + wordId).userId(userId).wordId(wordId).build().toDocument();
    }

    private static JsonNode likedWordsPage(final String userId) {
        final Result result = Helpers.route(as(userId, Helpers.fakeRequest(GET, "/api/v1/likes/words")));
        Assert.assertEquals(Helpers.OK, result.status());
        return JsonUtil.jStringToJNode(contentAsString(result));
    }

    private static Http.RequestBuilder as(final String userId, final Http.RequestBuilder request) {
        return request.session("userId", userId);
    }

    private static Result like(final String userId, final String wordId) {
        final JsonNode body = JsonUtil.jStringToJNode("{\"wordId\":\"" + wordId + "\"}");
        return Helpers.route(as(userId, Helpers.fakeRequest(POST, "/api/v1/likes").bodyJson(body)));
    }

    private static Result unlike(final String userId, final String wordId) {
        return Helpers.route(as(userId, Helpers.fakeRequest(DELETE, "/api/v1/likes/" + wordId)));
    }

    private static List<String> likedWordIds(final String userId) {
        final Result result = Helpers.route(as(userId, Helpers.fakeRequest(GET, "/api/v1/likes")));
        Assert.assertEquals(Helpers.OK, result.status());
        final List<String> wordIds = new ArrayList<>();
        JsonUtil.jStringToJNode(contentAsString(result)).forEach(node -> wordIds.add(node.asText()));
        return wordIds;
    }

    private static long likeCount(final String wordId) {
        final Result result = Helpers.route(Helpers.fakeRequest(GET, "/api/v1/likes/count/" + wordId));
        Assert.assertEquals(Helpers.OK, result.status());
        return JsonUtil.jStringToJNode(contentAsString(result)).get("count").asLong();
    }

    @Test
    public void likeWord_notSignedIn_returnsUnauthorizedAndStoresNothing() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final JsonNode body = JsonUtil.jStringToJNode("{\"wordId\":\"" + WORD_ID + "\"}");
            final Result result = Helpers.route(Helpers.fakeRequest(POST, "/api/v1/likes").bodyJson(body));

            Assert.assertEquals(Helpers.UNAUTHORIZED, result.status());
            Assert.assertEquals(0, likeCount(WORD_ID));
        });
    }

    @Test
    public void unlikeWord_notSignedIn_returnsUnauthorized() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final Result result = Helpers.route(Helpers.fakeRequest(DELETE, "/api/v1/likes/" + WORD_ID));

            Assert.assertEquals(Helpers.UNAUTHORIZED, result.status());
        });
    }

    @Test
    public void getLikedWords_notSignedIn_returnsUnauthorized() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final Result result = Helpers.route(Helpers.fakeRequest(GET, "/api/v1/likes"));

            Assert.assertEquals(Helpers.UNAUTHORIZED, result.status());
        });
    }

    @Test
    public void likeWord_wordIdMissing_returnsBadRequest() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final JsonNode body = JsonUtil.jStringToJNode("{}");
            final Result result = Helpers.route(
                as(USER_A, Helpers.fakeRequest(POST, "/api/v1/likes").bodyJson(body)));

            Assert.assertEquals(Helpers.BAD_REQUEST, result.status());
        });
    }

    @Test
    public void likeWord_signedIn_wordIsLikedListedAndCounted() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final Result result = like(USER_A, WORD_ID);

            Assert.assertEquals(Helpers.OK, result.status());
            final JsonNode response = JsonUtil.jStringToJNode(contentAsString(result));
            Assert.assertTrue(response.get("liked").asBoolean());
            Assert.assertEquals(WORD_ID, response.get("wordId").asText());

            // What a page reload reads back
            Assert.assertEquals(1, likedWordIds(USER_A).size());
            Assert.assertTrue(likedWordIds(USER_A).contains(WORD_ID));
            Assert.assertEquals(1, likeCount(WORD_ID));
        });
    }

    @Test
    public void likeWord_sentTwice_wordStaysLikedAndIsCountedOnce() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            Assert.assertEquals(Helpers.OK, like(USER_A, WORD_ID).status());
            final Result second = like(USER_A, WORD_ID);

            Assert.assertEquals(Helpers.OK, second.status());
            Assert.assertTrue(JsonUtil.jStringToJNode(contentAsString(second)).get("liked").asBoolean());
            Assert.assertTrue(likedWordIds(USER_A).contains(WORD_ID));
            Assert.assertEquals(1, likeCount(WORD_ID));
        });
    }

    @Test
    public void unlikeWord_likedWord_likeIsGone() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            like(USER_A, WORD_ID);
            like(USER_A, OTHER_WORD_ID);

            final Result result = unlike(USER_A, WORD_ID);

            Assert.assertEquals(Helpers.OK, result.status());
            Assert.assertEquals(0, likeCount(WORD_ID));
            Assert.assertFalse(likedWordIds(USER_A).contains(WORD_ID));
            Assert.assertTrue(likedWordIds(USER_A).contains(OTHER_WORD_ID));
        });
    }

    @Test
    public void unlikeWord_wordNotLiked_returnsOkAndChangesNothing() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final Result result = unlike(USER_A, WORD_ID);

            Assert.assertEquals(Helpers.OK, result.status());
            Assert.assertEquals(0, likeCount(WORD_ID));
        });
    }

    @Test
    public void unlikeThenLikeAgain_wordIsLikedAndCountedOnce() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            like(USER_A, WORD_ID);
            unlike(USER_A, WORD_ID);
            like(USER_A, WORD_ID);

            Assert.assertTrue(likedWordIds(USER_A).contains(WORD_ID));
            Assert.assertEquals(1, likeCount(WORD_ID));
        });
    }

    @Test
    public void likes_ofTwoUsers_areCountedTogetherAndListedPerUser() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            like(USER_A, WORD_ID);
            like(USER_B, WORD_ID);
            Assert.assertEquals(2, likeCount(WORD_ID));

            unlike(USER_A, WORD_ID);

            Assert.assertEquals(1, likeCount(WORD_ID));
            Assert.assertFalse(likedWordIds(USER_A).contains(WORD_ID));
            Assert.assertTrue(likedWordIds(USER_B).contains(WORD_ID));
        });
    }

    @Test
    public void unlikeWord_sameLikeStoredTwice_removesEveryCopy() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            likes.insertOne(Like.builder().id("LIK-dup-1").userId(USER_A).wordId(WORD_ID).build().toDocument());
            likes.insertOne(Like.builder().id("LIK-dup-2").userId(USER_A).wordId(WORD_ID).build().toDocument());
            Assert.assertEquals(2, likeCount(WORD_ID));

            final Result result = unlike(USER_A, WORD_ID);

            Assert.assertEquals(Helpers.OK, result.status());
            Assert.assertEquals(0, likeCount(WORD_ID));
            Assert.assertFalse(likedWordIds(USER_A).contains(WORD_ID));
        });
    }

    /* Only an ACTIVE word can be liked */

    @Test
    public void likeWord_unknownWordId_returnsNotFoundAndStoresNothing() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final Result result = like(USER_A, UNKNOWN_WORD_ID);

            Assert.assertEquals(Helpers.NOT_FOUND, result.status());
            Assert.assertEquals("WORD_NOT_FOUND", JsonUtil.jStringToJNode(contentAsString(result)).get("code").asText());
            Assert.assertEquals(0, likes.countDocuments(Filters.eq("wordId", UNKNOWN_WORD_ID)));
        });
    }

    @Test
    public void likeWord_deletedWord_returnsNotFoundAndStoresNothing() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final Result result = like(USER_A, DELETED_WORD_ID);

            Assert.assertEquals(Helpers.NOT_FOUND, result.status());
            Assert.assertEquals(0, likes.countDocuments(Filters.eq("wordId", DELETED_WORD_ID)));
        });
    }

    /* The limit of likes per user */

    @Test
    public void likeWord_atTheLimit_returnsConflictWithACodeAndStoresNothing() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            storeLikes(USER_A, LIMIT);

            final Result result = like(USER_A, WORD_ID);

            Assert.assertEquals(Helpers.CONFLICT, result.status());
            final JsonNode response = JsonUtil.jStringToJNode(contentAsString(result));
            Assert.assertEquals("LIKE_LIMIT_REACHED", response.get("code").asText());
            Assert.assertEquals(LIMIT, response.get("limit").asInt());
            Assert.assertEquals(0, likeCount(WORD_ID));
            Assert.assertEquals(LIMIT, likedWordIds(USER_A).size());
        });
    }

    @Test
    public void likeWord_lastFreePlace_isTakenAndTheNextLikeIsRefused() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            storeLikes(USER_A, LIMIT - 1);

            Assert.assertEquals(Helpers.OK, like(USER_A, WORD_ID).status());
            Assert.assertEquals(Helpers.CONFLICT, like(USER_A, OTHER_WORD_ID).status());

            Assert.assertEquals(LIMIT, likedWordIds(USER_A).size());
            Assert.assertTrue(likedWordIds(USER_A).contains(WORD_ID));
            Assert.assertFalse(likedWordIds(USER_A).contains(OTHER_WORD_ID));
        });
    }

    @Test
    public void likeWord_alreadyLikedWordAtTheLimit_staysLiked() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            storeLikes(USER_A, LIMIT - 1);
            like(USER_A, WORD_ID);

            final Result again = like(USER_A, WORD_ID);

            Assert.assertEquals(Helpers.OK, again.status());
            Assert.assertTrue(JsonUtil.jStringToJNode(contentAsString(again)).get("liked").asBoolean());
            Assert.assertEquals(LIMIT, likedWordIds(USER_A).size());
        });
    }

    @Test
    public void likeWord_atTheLimit_worksAgainAfterAnUnlike() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            storeLikes(USER_A, LIMIT);
            Assert.assertEquals(Helpers.CONFLICT, like(USER_A, WORD_ID).status());

            Assert.assertEquals(Helpers.OK, unlike(USER_A, FILLER_WORD_ID_PREFIX + 0).status());
            final Result result = like(USER_A, WORD_ID);

            Assert.assertEquals(Helpers.OK, result.status());
            Assert.assertTrue(likedWordIds(USER_A).contains(WORD_ID));
            Assert.assertEquals(LIMIT, likedWordIds(USER_A).size());
        });
    }

    @Test
    public void likeWord_limitOfOneUser_doesNotStopAnotherUser() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            storeLikes(USER_A, LIMIT);

            Assert.assertEquals(Helpers.OK, like(USER_B, WORD_ID).status());
        });
    }

    /* The liked-words page: GET /api/v1/likes/words */

    @Test
    public void listLikedWords_notSignedIn_returnsUnauthorized() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final Result result = Helpers.route(Helpers.fakeRequest(GET, "/api/v1/likes/words"));

            Assert.assertEquals(Helpers.UNAUTHORIZED, result.status());
        });
    }

    @Test
    public void listLikedWords_noLikes_returnsNoWordsAndTheLimit() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final JsonNode page = likedWordsPage(USER_A);

            Assert.assertEquals(0, page.get("words").size());
            Assert.assertEquals(0, page.get("count").asInt());
            Assert.assertEquals(LIMIT, page.get("limit").asInt());
        });
    }

    @Test
    public void listLikedWords_givesSpellingMeaningAndPartOfSpeechNewestLikeFirst() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            like(USER_A, WORD_ID);
            like(USER_A, OTHER_WORD_ID);

            final JsonNode page = likedWordsPage(USER_A);

            Assert.assertEquals(2, page.get("count").asInt());
            final JsonNode likedWords = page.get("words");
            Assert.assertEquals(2, likedWords.size());
            final JsonNode newest = likedWords.get(0);
            Assert.assertEquals(OTHER_WORD_ID, newest.get("id").asText());
            Assert.assertEquals("অন্যপরীক্ষাশব্দ", newest.get("spelling").asText());
            Assert.assertTrue(newest.get("meaning").isNull());
            final JsonNode oldest = likedWords.get(1);
            Assert.assertEquals(WORD_ID, oldest.get("id").asText());
            Assert.assertEquals("পরীক্ষাশব্দ", oldest.get("spelling").asText());
            Assert.assertEquals("পরীক্ষার অর্থ", oldest.get("meaning").asText());
            Assert.assertEquals("বিশেষ্য", oldest.get("partOfSpeech").asText());
        });
    }

    @Test
    public void listLikedWords_wordLikedAgainAfterAnUnlike_movesToTheTop() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            like(USER_A, WORD_ID);
            like(USER_A, OTHER_WORD_ID);
            unlike(USER_A, WORD_ID);
            like(USER_A, WORD_ID);

            final JsonNode likedWords = likedWordsPage(USER_A).get("words");

            Assert.assertEquals(2, likedWords.size());
            Assert.assertEquals(WORD_ID, likedWords.get(0).get("id").asText());
            Assert.assertEquals(OTHER_WORD_ID, likedWords.get(1).get("id").asText());
        });
    }

    @Test
    public void listLikedWords_likesOfWordsThatAreGoneOrDeleted_areLeftOut() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            like(USER_A, WORD_ID);
            // Likes of earlier days can point at a word that was deleted since, or was never there
            likes.insertOne(storedLike(USER_A, DELETED_WORD_ID));
            likes.insertOne(storedLike(USER_A, UNKNOWN_WORD_ID));

            final JsonNode page = likedWordsPage(USER_A);

            Assert.assertEquals(1, page.get("words").size());
            Assert.assertEquals(WORD_ID, page.get("words").get(0).get("id").asText());
            Assert.assertEquals(3, page.get("count").asInt());
        });
    }

    @Test
    public void listLikedWords_showsOnlyTheSignedInUsersLikes() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            like(USER_A, WORD_ID);
            like(USER_B, OTHER_WORD_ID);

            final JsonNode likedWords = likedWordsPage(USER_A).get("words");

            Assert.assertEquals(1, likedWords.size());
            Assert.assertEquals(WORD_ID, likedWords.get(0).get("id").asText());
        });
    }

    /* Indexes of the Likes collection */

    @Test
    public void likeStore_createsTheTwoIndexesAndNeitherIsUnique() {
        likes.dropIndexes(); // so the indexes found below are the ones this store creates
        new LikeStoreMongoImpl(likes);

        final List<String> indexKeys = new ArrayList<>();
        for (final Document index : likes.listIndexes()) {
            indexKeys.add(index.get("key", Document.class).toJson());
            Assert.assertNotEquals("No index on Likes may be unique: " + index.toJson(),
                Boolean.TRUE, index.getBoolean("unique"));
        }
        Assert.assertTrue(indexKeys.toString(), indexKeys.contains("{\"userId\": 1, \"status\": 1}"));
        Assert.assertTrue(indexKeys.toString(), indexKeys.contains("{\"wordId\": 1, \"status\": 1}"));
    }
}
