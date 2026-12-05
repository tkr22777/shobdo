package integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import common.stores.MongoStoreFactory;
import like.objects.Like;
import org.bson.Document;
import org.junit.After;
import org.junit.Assert;
import org.junit.Test;
import play.mvc.Http;
import play.mvc.Result;
import play.test.Helpers;
import play.test.WithApplication;
import utilities.JsonUtil;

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

    private final MongoCollection<Document> likes = MongoStoreFactory.getLikesCollection();

    @After
    public void removeTestLikes() {
        likes.deleteMany(Filters.in("userId", USER_A, USER_B));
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
}
