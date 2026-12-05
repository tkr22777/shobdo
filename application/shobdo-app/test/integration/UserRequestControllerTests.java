package integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import common.stores.MongoStoreFactory;
import org.bson.Document;
import org.junit.After;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Test;
import play.mvc.Http;
import play.mvc.Result;
import play.test.Helpers;
import play.test.WithApplication;
import request.objects.RequestOperation;
import request.objects.TargetType;
import request.objects.UserRequest;
import utilities.JsonUtil;
import word.caches.WordCache;
import word.objects.Word;

import java.util.Collections;
import java.util.HashMap;

import static play.test.Helpers.DELETE;
import static play.test.Helpers.GET;
import static play.test.Helpers.POST;
import static play.test.Helpers.PUT;
import static play.test.Helpers.contentAsString;

/** Suggesting a new word and approving it, with the signed-in user set on the fake request's session. */
public class UserRequestControllerTests extends WithApplication {

    private static final String USER_A = "USR-request-test-a";
    private static final String USER_B = "USR-request-test-b";
    private static final String REVIEWER = "USR-request-test-reviewer";

    private static final String NEW_SPELLING = "প্রস্তাবপরীক্ষাশব্দ";
    private static final String EXISTING_SPELLING = "আছেপরীক্ষাশব্দ";
    private static final String DELETED_SPELLING = "মোছাপ্রস্তাবপরীক্ষাশব্দ";
    private static final String EXISTING_WORD_ID = "WD-request-test-existing";
    private static final String DELETED_WORD_ID = "WD-request-test-deleted";
    private static final String OLD_REQUEST_ID = "REQ-request-test-old-meaning";

    private final MongoCollection<Document> requests = MongoStoreFactory.getUserRequestsCollection();
    private final MongoCollection<Document> words = MongoStoreFactory.getWordCollection();

    /* The dictionary has EXISTING_SPELLING, and DELETED_SPELLING as a deleted entry. NEW_SPELLING is not in it. */
    @Before
    public void createTestWords() {
        removeTestData();
        words.insertOne(Word.builder().id(EXISTING_WORD_ID).spelling(EXISTING_SPELLING).build().toDocument());
        words.insertOne(Word.builder().id(DELETED_WORD_ID).spelling(DELETED_SPELLING).build().toDeletedDocument());
    }

    /* Removes only what these tests stored, never the whole collection */
    @After
    public void removeTestData() {
        requests.deleteMany(Filters.or(
            Filters.in("submitterId", USER_A, USER_B),
            Filters.in("requestBody.spelling", NEW_SPELLING, EXISTING_SPELLING, DELETED_SPELLING)));
        words.deleteMany(Filters.in("spelling", NEW_SPELLING, EXISTING_SPELLING, DELETED_SPELLING));
        // a word created through the API stays in the in-memory cache after it is removed from the collection
        WordCache.getCache().flushCache();
    }

    private static Http.RequestBuilder as(final String userId, final String role, final Http.RequestBuilder request) {
        return request.session("userId", userId).session("userRole", role);
    }

    private static JsonNode spellingBody(final String spelling) {
        return JsonUtil.objectToJNode(Collections.singletonMap("spelling", spelling));
    }

    private static Result suggest(final String userId, final String spelling) {
        return Helpers.route(as(userId, "USER",
            Helpers.fakeRequest(POST, "/api/v1/requests/words").bodyJson(spellingBody(spelling))));
    }

    private static Result approve(final String userId, final String role, final String requestId) {
        return Helpers.route(as(userId, role, Helpers.fakeRequest(POST, "/api/v1/requests/" + requestId + "/approve")));
    }

    private static JsonNode json(final Result result) {
        return JsonUtil.jStringToJNode(contentAsString(result));
    }

    private static JsonNode mySubmissions(final String userId) {
        final Result result = Helpers.route(as(userId, "USER", Helpers.fakeRequest(GET, "/api/v1/requests/mine")));
        Assert.assertEquals(Helpers.OK, result.status());
        return json(result);
    }

    /* The status the dictionary answers when the word is looked up: 200 when it is an entry, 404 when not */
    private static int lookUp(final String spelling) {
        return Helpers.route(Helpers.fakeRequest(POST, "/api/v1/words/postget").bodyJson(spellingBody(spelling))).status();
    }

    private long storedRequestCount() {
        return requests.countDocuments(Filters.in("submitterId", USER_A, USER_B));
    }

    private void assertRefused(final int expectedStatus, final String expectedCode, final Result result) {
        Assert.assertEquals(expectedStatus, result.status());
        final JsonNode answer = json(result);
        Assert.assertEquals(expectedCode, answer.get("code").asText());
        Assert.assertTrue(answer.get("error").asText().length() > 0);
    }

    @Test
    public void suggestWord_newWord_returnsCreatedAndShowsInMySubmissions() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final Result result = suggest(USER_A, NEW_SPELLING);

            Assert.assertEquals(Helpers.CREATED, result.status());
            final JsonNode request = json(result);
            Assert.assertTrue(request.get("id").asText().startsWith("REQ-"));
            Assert.assertEquals(USER_A, request.get("submitterId").asText());
            Assert.assertEquals("WORD", request.get("targetType").asText());
            Assert.assertEquals("CREATE", request.get("operation").asText());
            Assert.assertEquals(spellingBody(NEW_SPELLING), request.get("requestBody"));

            final JsonNode mine = mySubmissions(USER_A);
            Assert.assertEquals(1, mine.size());
            Assert.assertEquals(NEW_SPELLING, mine.get(0).get("requestBody").get("spelling").asText());
            Assert.assertEquals(0, mySubmissions(USER_B).size());
            // a suggestion is not a word yet
            Assert.assertEquals(Helpers.NOT_FOUND, lookUp(NEW_SPELLING));
        });
    }

    @Test
    public void suggestWord_spellingWithSpaces_storesTheTrimmedSpelling() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final Result result = suggest(USER_A, "  " + NEW_SPELLING + " ");

            Assert.assertEquals(Helpers.CREATED, result.status());
            Assert.assertEquals(NEW_SPELLING, mySubmissions(USER_A).get(0).get("requestBody").get("spelling").asText());
        });
    }

    @Test
    public void suggestWord_wordIsInDictionary_returnsConflictWordExists() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            assertRefused(Helpers.CONFLICT, "WORD_EXISTS", suggest(USER_A, EXISTING_SPELLING));
            assertRefused(Helpers.CONFLICT, "WORD_EXISTS", suggest(USER_A, " " + EXISTING_SPELLING + " "));

            Assert.assertEquals(0, storedRequestCount());
        });
    }

    @Test
    public void suggestWord_wordWasDeletedFromDictionary_returnsCreated() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            Assert.assertEquals(Helpers.CREATED, suggest(USER_A, DELETED_SPELLING).status());
        });
    }

    @Test
    public void suggestWord_sameWordAgain_returnsConflictAlreadySuggested() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            Assert.assertEquals(Helpers.CREATED, suggest(USER_A, NEW_SPELLING).status());

            assertRefused(Helpers.CONFLICT, "ALREADY_SUGGESTED", suggest(USER_A, NEW_SPELLING));
            assertRefused(Helpers.CONFLICT, "ALREADY_SUGGESTED", suggest(USER_B, NEW_SPELLING));

            Assert.assertEquals(1, storedRequestCount());
        });
    }

    @Test
    public void suggestWord_foreignScriptOrEmptySpelling_returnsBadRequestInvalidSpelling() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            assertRefused(Helpers.BAD_REQUEST, "INVALID_SPELLING", suggest(USER_A, "शब्द")); // Devanagari
            assertRefused(Helpers.BAD_REQUEST, "INVALID_SPELLING", suggest(USER_A, "   "));

            Assert.assertEquals(0, storedRequestCount());
        });
    }

    @Test
    public void suggestWord_notSignedIn_returnsUnauthorizedAndStoresNothing() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final long before = requests.countDocuments();

            final Result result = Helpers.route(
                Helpers.fakeRequest(POST, "/api/v1/requests/words").bodyJson(spellingBody(NEW_SPELLING)));

            Assert.assertEquals(Helpers.UNAUTHORIZED, result.status());
            Assert.assertEquals(before, requests.countDocuments());
        });
    }

    /* Suggesting a meaning, a change to a meaning or to a word is gone, also for a signed-in reviewer */
    @Test
    public void removedSuggestionEndpoints_returnNotFound() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final String word = "/api/v1/requests/words/" + EXISTING_WORD_ID;
            final JsonNode meaning = JsonUtil.jStringToJNode("{\"text\":\"একটি অর্থ\"}");
            final Http.RequestBuilder[] removed = {
                Helpers.fakeRequest(PUT, word).bodyJson(spellingBody(NEW_SPELLING)),
                Helpers.fakeRequest(POST, word + "/meanings").bodyJson(meaning),
                Helpers.fakeRequest(PUT, word + "/meanings").bodyJson(meaning),
                Helpers.fakeRequest(DELETE, word + "/meanings/MNG-request-test"),
            };
            for (final Http.RequestBuilder request : removed) {
                final Result result = Helpers.route(as(USER_A, "REVIEWER", request));

                Assert.assertEquals(request.method() + " " + request.uri(), Helpers.NOT_FOUND, result.status());
            }
            Assert.assertEquals(0, storedRequestCount());
        });
    }

    @Test
    public void approve_byReviewer_createsTheWordAndClosesTheRequest() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final String requestId = json(suggest(USER_A, NEW_SPELLING)).get("id").asText();

            final Result result = approve(REVIEWER, "REVIEWER", requestId);

            Assert.assertEquals(Helpers.OK, result.status());
            Assert.assertEquals(Helpers.OK, lookUp(NEW_SPELLING));
            Assert.assertEquals(0, mySubmissions(USER_A).size());
            final Document stored = requests.find(Filters.eq("id", requestId)).first();
            Assert.assertEquals("DELETED", stored.getString("status"));
            Assert.assertEquals(REVIEWER, stored.getString("deleterId"));
            // the word is an entry now, so it cannot be suggested again
            assertRefused(Helpers.CONFLICT, "WORD_EXISTS", suggest(USER_B, NEW_SPELLING));
        });
    }

    @Test
    public void approve_byUserWithoutReviewerRole_returnsForbiddenAndCreatesNothing() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final String requestId = json(suggest(USER_A, NEW_SPELLING)).get("id").asText();

            final Result result = approve(USER_A, "USER", requestId);

            Assert.assertEquals(Helpers.FORBIDDEN, result.status());
            Assert.assertEquals(Helpers.NOT_FOUND, lookUp(NEW_SPELLING));
            Assert.assertEquals(1, mySubmissions(USER_A).size());
        });
    }

    /* Stores a request of a kind that could be made before, the way it is in the database */
    private void storeOldRequest(final TargetType targetType, final RequestOperation operation, final JsonNode body) {
        final HashMap<TargetType, String> targetIds = new HashMap<>();
        targetIds.put(TargetType.WORD, EXISTING_WORD_ID);
        requests.insertOne(UserRequest.builder()
            .id(OLD_REQUEST_ID)
            .submitterId(USER_A)
            .targetIds(targetIds)
            .targetType(targetType)
            .operation(operation)
            .requestBody(body)
            .build()
            .toDocument());
    }

    /* A word-update request stored before they were removed. Its body would pass as a new word,
       so only the check of the kind keeps it from creating one. */
    @Test
    public void approve_oldWordUpdateRequest_returnsBadRequestAndCreatesNothing() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            storeOldRequest(TargetType.WORD, RequestOperation.UPDATE, spellingBody(NEW_SPELLING));

            final Result result = approve(REVIEWER, "REVIEWER", OLD_REQUEST_ID);

            Assert.assertEquals(Helpers.BAD_REQUEST, result.status());
            Assert.assertEquals(Helpers.NOT_FOUND, lookUp(NEW_SPELLING));
            Assert.assertEquals("ACTIVE", requests.find(Filters.eq("id", OLD_REQUEST_ID)).first().getString("status"));
        });
    }

    /* A meaning suggestion stored before they were removed: it is refused and stays pending */
    @Test
    public void approve_oldMeaningRequest_returnsBadRequestAndLeavesItPending() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            storeOldRequest(TargetType.MEANING, RequestOperation.CREATE,
                JsonUtil.jStringToJNode("{\"text\":\"একটি অর্থ\"}"));

            final Result result = approve(REVIEWER, "REVIEWER", OLD_REQUEST_ID);

            Assert.assertEquals(Helpers.BAD_REQUEST, result.status());
            Assert.assertEquals("ACTIVE", requests.find(Filters.eq("id", OLD_REQUEST_ID)).first().getString("status"));
            Assert.assertEquals(1, mySubmissions(USER_A).size());
            final Result word = Helpers.route(Helpers.fakeRequest(GET, "/api/v1/words/" + EXISTING_WORD_ID));
            Assert.assertFalse(contentAsString(word).contains("একটি অর্থ"));
        });
    }
}
