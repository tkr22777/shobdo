package integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;
import common.stores.MongoStoreFactory;
import org.bson.Document;
import org.junit.After;
import org.junit.Assert;
import org.junit.Assume;
import org.junit.Test;
import play.libs.Json;
import play.mvc.Http;
import play.mvc.Result;
import play.test.Helpers;
import play.test.WithApplication;
import unit.WordTestFixtures;
import utilities.JsonUtil;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static play.test.Helpers.DELETE;
import static play.test.Helpers.GET;
import static play.test.Helpers.POST;
import static play.test.Helpers.contentAsString;

/**
 * Playing a test over HTTP, as a visitor (no session) and as signed-in users (session on the fake
 * request). Time cannot be waited for here, so a test that needs a late attempt moves the stored
 * start and expiry into the past.
 */
public class TestAttemptControllerTests extends WithApplication {

    private static final String ATTEMPTS = "/api/v1/test-attempts";
    private static final String USER_A = "USR-attempt-test-a";
    private static final String USER_B = "USR-attempt-test-b";
    private static final String VISITOR = null;

    private final MongoCollection<Document> tests = MongoStoreFactory.getWordTestsCollection();
    private final MongoCollection<Document> attempts = MongoStoreFactory.getWordTestAttemptsCollection();
    private final List<String> createdTestIds = new ArrayList<>();

    @After
    public void removeWhatTheTestCreated() {
        attempts.deleteMany(Filters.in("testId", createdTestIds));
        attempts.deleteMany(Filters.in("userId", USER_A, USER_B));
        tests.deleteMany(Filters.in("id", createdTestIds));
    }

    private static Http.RequestBuilder as(final String userId, final Http.RequestBuilder request) {
        return userId == null ? request : request.session("userId", userId);
    }

    private static JsonNode json(final Result result) {
        return JsonUtil.jStringToJNode(contentAsString(result));
    }

    /** Puts one test with known answers in the bank (WordTestFixtures.questions). */
    private String createTest() {
        final ObjectNode body = Json.newObject();
        body.set("questions", JsonUtil.objectToJNode(WordTestFixtures.questions(40)));
        final Result result = Helpers.route(Helpers.fakeRequest(POST, "/api/v1/tests").bodyJson(body)
            .session("userId", "USR-attempt-test-admin").session("userRole", "ADMIN"));
        Assert.assertEquals(Helpers.CREATED, result.status());
        final String id = json(result).get("id").asText();
        createdTestIds.add(id);
        return id;
    }

    /** Starts attempts until one is on a test this class created (other tests may be in the bank). */
    private JsonNode start(final String userId) {
        for (int i = 0; i < 200; i++) {
            final Result result = Helpers.route(as(userId, Helpers.fakeRequest(POST, ATTEMPTS)));
            Assert.assertEquals(Helpers.CREATED, result.status());
            final JsonNode attempt = json(result);
            if (createdTestIds.contains(attempt.get("testId").asText())) {
                return attempt;
            }
            attempts.deleteMany(Filters.eq("id", attempt.get("id").asText()));
        }
        throw new AssertionError("no attempt landed on a test of this class");
    }

    private static Result answer(final String userId, final String attemptId, final String questionId, final String optionId) {
        final ObjectNode body = Json.newObject();
        body.put("questionId", questionId);
        body.put("optionId", optionId);
        return Helpers.route(as(userId, Helpers.fakeRequest(POST, ATTEMPTS + "/" + attemptId + "/answers").bodyJson(body)));
    }

    private static Result answerRight(final String userId, final String attemptId, final int questionNumber) {
        return answer(userId, attemptId, "Q" + questionNumber, WordTestFixtures.correctOptionId(questionNumber));
    }

    private static Result answerWrong(final String userId, final String attemptId, final int questionNumber) {
        return answer(userId, attemptId, "Q" + questionNumber, WordTestFixtures.wrongOptionId(questionNumber));
    }

    private static Result get(final String userId, final String attemptId) {
        return Helpers.route(as(userId, Helpers.fakeRequest(GET, ATTEMPTS + "/" + attemptId)));
    }

    private static Result finish(final String userId, final String attemptId) {
        return Helpers.route(as(userId, Helpers.fakeRequest(POST, ATTEMPTS + "/" + attemptId + "/finish")));
    }

    private static List<String> historyIds(final String userId) {
        final Result result = Helpers.route(as(userId, Helpers.fakeRequest(GET, ATTEMPTS)));
        Assert.assertEquals(Helpers.OK, result.status());
        final List<String> ids = new ArrayList<>();
        json(result).forEach(attempt -> ids.add(attempt.get("id").asText()));
        return ids;
    }

    private Document stored(final String attemptId) {
        return attempts.find(Filters.eq("id", attemptId)).first();
    }

    /** As if the attempt had started `millisAgo` earlier. */
    private void moveIntoThePast(final String attemptId, final long millisAgo) {
        final Document doc = stored(attemptId);
        attempts.updateOne(Filters.eq("id", attemptId), Updates.combine(
            Updates.set("startedAt", doc.getLong("startedAt") - millisAgo),
            Updates.set("expiresAt", doc.getLong("expiresAt") - millisAgo)));
    }

    private static void assertScore(final JsonNode score, final int correct, final int wrong, final int unanswered) {
        Assert.assertEquals(correct, score.get("correct").asInt());
        Assert.assertEquals(wrong, score.get("wrong").asInt());
        Assert.assertEquals(unanswered, score.get("unanswered").asInt());
        Assert.assertEquals(40, score.get("total").asInt());
    }

    /* Start */

    @Test
    public void start_emptyBank_isServiceUnavailable() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            Assume.assumeTrue(tests.countDocuments(Filters.eq("status", "ACTIVE")) == 0);

            final Result result = Helpers.route(Helpers.fakeRequest(POST, ATTEMPTS));

            Assert.assertEquals(Helpers.SERVICE_UNAVAILABLE, result.status());
        });
    }

    @Test
    public void start_onlyTestWasDeletedFromTheBank_isServiceUnavailable() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final String testId = createTest();
            Assert.assertEquals(Helpers.OK, Helpers.route(Helpers.fakeRequest(DELETE, "/api/v1/tests/" + testId)
                .session("userId", "USR-attempt-test-admin").session("userRole", "ADMIN")).status());
            Assume.assumeTrue(tests.countDocuments(Filters.eq("status", "ACTIVE")) == 0);

            final Result result = Helpers.route(Helpers.fakeRequest(POST, ATTEMPTS));

            Assert.assertEquals(Helpers.SERVICE_UNAVAILABLE, result.status());
        });
    }

    @Test
    public void start_visitor_getsQuestionsWithoutAnswersAndTwoMinutesOnTheServersClock() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final String testId = createTest();
            final long before = System.currentTimeMillis();

            final Result result = Helpers.route(Helpers.fakeRequest(POST, ATTEMPTS));

            Assert.assertEquals(Helpers.CREATED, result.status());
            Assert.assertFalse(contentAsString(result).contains("correctOptionId"));
            final JsonNode attempt = json(result);
            final String attemptId = attempt.get("id").asText();
            try {
                Assert.assertTrue(attemptId.startsWith("WTA-"));
                Assert.assertEquals("IN_PROGRESS", attempt.get("state").asText());
                Assert.assertTrue(attempt.get("startedAt").asLong() >= before);
                Assert.assertEquals(attempt.get("startedAt").asLong(), attempt.get("serverNow").asLong());
                Assert.assertEquals(attempt.get("startedAt").asLong() + 120_000, attempt.get("expiresAt").asLong());
                Assert.assertEquals(120, attempt.get("secondsLeft").asInt());
                Assert.assertFalse(attempt.has("finishedAt"));
                assertScore(attempt.get("score"), 0, 0, 40);
                Assert.assertEquals(40, attempt.get("questions").size());
                final JsonNode first = attempt.get("questions").get(0);
                Assert.assertEquals("Q1", first.get("id").asText());
                Assert.assertEquals(4, first.get("options").size());
                Assert.assertTrue(first.get("options").get(0).has("text"));

                final Document doc = stored(attemptId);
                Assert.assertNull(doc.get("userId"));
                Assert.assertEquals(
                    new Date(attempt.get("startedAt").asLong() + TimeUnit.HOURS.toMillis(24)), doc.get("purgeAt"));
                if (attempt.get("testId").asText().equals(testId)) {
                    Assert.assertEquals(WordTestFixtures.spelling(1), first.get("spelling").asText());
                }
            } finally {
                attempts.deleteMany(Filters.eq("id", attemptId));
            }
        });
    }

    @Test
    public void start_signedIn_attemptBelongsToTheUserAndIsNotRemovedByTime() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            createTest();

            final JsonNode attempt = start(USER_A);

            final Document doc = stored(attempt.get("id").asText());
            Assert.assertEquals(USER_A, doc.getString("userId"));
            Assert.assertFalse(doc.containsKey("purgeAt"));
            Assert.assertEquals("IN_PROGRESS", doc.getString("state"));
        });
    }

    @Test
    public void indexes_forTheHistoryAndForRemovingVisitorAttempts_areCreatedWhenTheAppStarts() {
        // dropped first, so the test sees what this start of the app creates (not an earlier run)
        attempts.dropIndexes();
        Helpers.running(Helpers.fakeApplication(), () -> {
            createTest();
            start(VISITOR);

            Document history = null;
            Document purge = null;
            for (final Document index : attempts.listIndexes()) {
                final Document key = (Document) index.get("key");
                if (key.containsKey("userId") && key.containsKey("startedAt")) {
                    history = index;
                }
                if (key.containsKey("purgeAt")) {
                    purge = index;
                }
            }
            // Mongo refuses to build an index when its disk is nearly full: see @TAS001 in the log
            Assert.assertNotNull("no index on userId + startedAt", history);
            Assert.assertEquals(-1, ((Document) history.get("key")).getInteger("startedAt").intValue());
            Assert.assertNotNull("no TTL index on purgeAt", purge);
            Assert.assertEquals(0L, ((Number) purge.get("expireAfterSeconds")).longValue());
        });
    }

    /* Answer */

    @Test
    public void answer_rightThenWrong_eachSaysWhetherItWasRightAndTheScoreSoFar() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            createTest();
            final String attemptId = start(VISITOR).get("id").asText();

            final Result right = answerRight(VISITOR, attemptId, 1);
            final Result wrong = answerWrong(VISITOR, attemptId, 2);

            Assert.assertEquals(Helpers.OK, right.status());
            final JsonNode rightJson = json(right);
            Assert.assertTrue(rightJson.get("correct").asBoolean());
            Assert.assertEquals("Q1", rightJson.get("questionId").asText());
            Assert.assertEquals(WordTestFixtures.correctOptionId(1), rightJson.get("correctOptionId").asText());
            Assert.assertEquals(WordTestFixtures.correctOptionId(1), rightJson.get("selectedOptionId").asText());
            assertScore(rightJson.get("score"), 1, 0, 39);
            Assert.assertTrue(rightJson.get("secondsLeft").asInt() > 100);
            Assert.assertTrue(rightJson.get("serverNow").asLong() > 0);

            Assert.assertEquals(Helpers.OK, wrong.status());
            final JsonNode wrongJson = json(wrong);
            Assert.assertFalse(wrongJson.get("correct").asBoolean());
            Assert.assertEquals(WordTestFixtures.correctOptionId(2), wrongJson.get("correctOptionId").asText());
            assertScore(wrongJson.get("score"), 1, 1, 38);
        });
    }

    @Test
    public void answer_sameQuestionAgain_isConflictAndTheFirstAnswerStays() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            createTest();
            final String attemptId = start(VISITOR).get("id").asText();
            answerWrong(VISITOR, attemptId, 1);

            final Result again = answerRight(VISITOR, attemptId, 1);

            Assert.assertEquals(Helpers.CONFLICT, again.status());
            Assert.assertEquals("ALREADY_ANSWERED", json(again).get("code").asText());
            Assert.assertFalse(contentAsString(again).contains("correctOptionId"));
            final JsonNode attempt = json(get(VISITOR, attemptId));
            assertScore(attempt.get("score"), 0, 1, 39);
            Assert.assertEquals(WordTestFixtures.wrongOptionId(1),
                attempt.get("questions").get(0).get("selectedOptionId").asText());
        });
    }

    @Test
    public void answer_badRequests_areRejected() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            createTest();
            final String attemptId = start(VISITOR).get("id").asText();

            Assert.assertEquals(Helpers.BAD_REQUEST, answer(VISITOR, attemptId, "Q99", "A").status());
            Assert.assertEquals(Helpers.BAD_REQUEST, answer(VISITOR, attemptId, "Q1", "E").status());
            Assert.assertEquals(Helpers.BAD_REQUEST, Helpers.route(Helpers.fakeRequest(
                POST, ATTEMPTS + "/" + attemptId + "/answers").bodyJson(JsonUtil.jStringToJNode("{\"questionId\":\"Q1\"}"))).status());
            Assert.assertEquals(Helpers.NOT_FOUND, answer(VISITOR, "WTA-no-such-attempt", "Q1", "A").status());

            assertScore(json(get(VISITOR, attemptId)).get("score"), 0, 0, 40);
        });
    }

    @Test
    public void get_whileInProgress_showsTheRightOptionOnlyForAnsweredQuestions() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            createTest();
            final String attemptId = start(VISITOR).get("id").asText();
            answerWrong(VISITOR, attemptId, 1);

            final JsonNode attempt = json(get(VISITOR, attemptId));

            Assert.assertEquals("IN_PROGRESS", attempt.get("state").asText());
            final JsonNode answered = attempt.get("questions").get(0);
            Assert.assertEquals(WordTestFixtures.correctOptionId(1), answered.get("correctOptionId").asText());
            Assert.assertFalse(answered.get("correct").asBoolean());
            for (int i = 1; i < 40; i++) {
                final JsonNode unanswered = attempt.get("questions").get(i);
                Assert.assertFalse(unanswered.has("correctOptionId"));
                Assert.assertFalse(unanswered.has("correct"));
                Assert.assertFalse(unanswered.has("selectedOptionId"));
            }
        });
    }

    /* Time */

    @Test
    public void afterTheTime_answersAreRefusedAndTheAttemptIsFinishedWithItsScore() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            createTest();
            final String attemptId = start(VISITOR).get("id").asText();
            answerRight(VISITOR, attemptId, 1);
            answerWrong(VISITOR, attemptId, 2);
            moveIntoThePast(attemptId, 123_000);

            final Result late = answerRight(VISITOR, attemptId, 3);

            Assert.assertEquals(Helpers.CONFLICT, late.status());
            Assert.assertEquals("ATTEMPT_OVER", json(late).get("code").asText());
            Assert.assertFalse(contentAsString(late).contains("correctOptionId"));
            final JsonNode attempt = json(get(VISITOR, attemptId));
            Assert.assertEquals("FINISHED", attempt.get("state").asText());
            Assert.assertEquals(attempt.get("expiresAt").asLong(), attempt.get("finishedAt").asLong());
            Assert.assertEquals(0, attempt.get("secondsLeft").asInt());
            assertScore(attempt.get("score"), 1, 1, 38);
            Assert.assertEquals(40, attempt.get("questions").size());
            Assert.assertFalse(attempt.get("questions").get(2).has("correctOptionId"));
            Assert.assertEquals("FINISHED", stored(attemptId).getString("state"));
        });
    }

    @Test
    public void withinTheGracePeriod_anAnswerIsStillAccepted() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            createTest();
            final String attemptId = start(VISITOR).get("id").asText();
            moveIntoThePast(attemptId, 120_500);

            final Result result = answerRight(VISITOR, attemptId, 1);

            Assert.assertEquals(Helpers.OK, result.status());
            Assert.assertEquals(0, json(result).get("secondsLeft").asInt());
        });
    }

    @Test
    public void finish_early_returnsTheFinalScoreAndRefusesLaterAnswers() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            createTest();
            final String attemptId = start(VISITOR).get("id").asText();
            answerRight(VISITOR, attemptId, 1);

            final Result result = finish(VISITOR, attemptId);

            Assert.assertEquals(Helpers.OK, result.status());
            final JsonNode finished = json(result);
            Assert.assertEquals("FINISHED", finished.get("state").asText());
            Assert.assertTrue(finished.get("finishedAt").asLong() <= finished.get("expiresAt").asLong());
            assertScore(finished.get("score"), 1, 0, 39);
            Assert.assertEquals(Helpers.CONFLICT, answerRight(VISITOR, attemptId, 2).status());
            Assert.assertEquals(finished.get("finishedAt").asLong(),
                json(finish(VISITOR, attemptId)).get("finishedAt").asLong());
        });
    }

    @Test
    public void testDeletedFromTheBank_anAttemptOnItStillWorks() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final String testId = createTest();
            final String attemptId = start(VISITOR).get("id").asText();
            final Result deleted = Helpers.route(Helpers.fakeRequest(DELETE, "/api/v1/tests/" + testId)
                .session("userId", "USR-attempt-test-admin").session("userRole", "ADMIN"));
            Assert.assertEquals(Helpers.OK, deleted.status());

            Assert.assertEquals(Helpers.OK, answerRight(VISITOR, attemptId, 1).status());
            assertScore(json(finish(VISITOR, attemptId)).get("score"), 1, 0, 39);
        });
    }

    /* Whose attempt */

    @Test
    public void signedInUsersAttempt_isNotFoundForAnyoneElse() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            createTest();
            final String attemptId = start(USER_A).get("id").asText();

            Assert.assertEquals(Helpers.NOT_FOUND, get(USER_B, attemptId).status());
            Assert.assertEquals(Helpers.NOT_FOUND, get(VISITOR, attemptId).status());
            Assert.assertEquals(Helpers.NOT_FOUND, answerRight(USER_B, attemptId, 1).status());
            Assert.assertEquals(Helpers.NOT_FOUND, answerRight(VISITOR, attemptId, 1).status());
            Assert.assertEquals(Helpers.NOT_FOUND, finish(USER_B, attemptId).status());
            Assert.assertEquals(Helpers.NOT_FOUND, finish(VISITOR, attemptId).status());

            Assert.assertEquals(Helpers.OK, answerRight(USER_A, attemptId, 1).status());
            final JsonNode attempt = json(get(USER_A, attemptId));
            Assert.assertEquals("IN_PROGRESS", attempt.get("state").asText());
            assertScore(attempt.get("score"), 1, 0, 39);
        });
    }

    @Test
    public void visitorsAttempt_isReachableByItsIdOnly_andHasNoHistory() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            createTest();
            final String attemptId = start(VISITOR).get("id").asText();

            Assert.assertEquals(Helpers.OK, answerRight(VISITOR, attemptId, 1).status());
            Assert.assertEquals(Helpers.OK, get(USER_A, attemptId).status());
            Assert.assertFalse(historyIds(USER_A).contains(attemptId));
        });
    }

    /* History */

    @Test
    public void history_notSignedIn_isUnauthorized() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            Assert.assertEquals(Helpers.UNAUTHORIZED, Helpers.route(Helpers.fakeRequest(GET, ATTEMPTS)).status());
        });
    }

    @Test
    public void history_signedIn_listsOwnAttemptsNewestFirstInTheirTrueState() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            createTest();
            final String old = start(USER_A).get("id").asText();
            answerRight(USER_A, old, 1);
            moveIntoThePast(old, 300_000);
            final String current = start(USER_A).get("id").asText();
            final String someoneElses = start(USER_B).get("id").asText();

            final Result result = Helpers.route(as(USER_A, Helpers.fakeRequest(GET, ATTEMPTS)));

            Assert.assertEquals(Helpers.OK, result.status());
            Assert.assertFalse(contentAsString(result).contains("questions"));
            Assert.assertFalse(contentAsString(result).contains(someoneElses));
            final JsonNode history = json(result);
            Assert.assertEquals(2, history.size());
            Assert.assertEquals(current, history.get(0).get("id").asText());
            Assert.assertEquals("IN_PROGRESS", history.get(0).get("state").asText());
            Assert.assertEquals(old, history.get(1).get("id").asText());
            Assert.assertEquals("FINISHED", history.get(1).get("state").asText());
            Assert.assertEquals(history.get(1).get("expiresAt").asLong(), history.get(1).get("finishedAt").asLong());
            assertScore(history.get(1).get("score"), 1, 0, 39);
            Assert.assertEquals("FINISHED", stored(old).getString("state"));
        });
    }

    /* Delete */

    @Test
    public void delete_notSignedIn_isUnauthorized() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            createTest();
            final String attemptId = start(VISITOR).get("id").asText();

            final Result result = Helpers.route(Helpers.fakeRequest(DELETE, ATTEMPTS + "/" + attemptId));

            Assert.assertEquals(Helpers.UNAUTHORIZED, result.status());
            Assert.assertEquals(Helpers.OK, get(VISITOR, attemptId).status());
        });
    }

    @Test
    public void delete_byItsOwner_removesItFromTheHistory_othersCannot() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            createTest();
            final String kept = start(USER_A).get("id").asText();
            final String removed = start(USER_A).get("id").asText();
            final String visitors = start(VISITOR).get("id").asText();

            final Result byOther = Helpers.route(as(USER_B, Helpers.fakeRequest(DELETE, ATTEMPTS + "/" + removed)));
            Assert.assertEquals(Helpers.NOT_FOUND, byOther.status());
            Assert.assertTrue(historyIds(USER_A).contains(removed));
            Assert.assertEquals(Helpers.NOT_FOUND,
                Helpers.route(as(USER_A, Helpers.fakeRequest(DELETE, ATTEMPTS + "/" + visitors))).status());

            final Result byOwner = Helpers.route(as(USER_A, Helpers.fakeRequest(DELETE, ATTEMPTS + "/" + removed)));

            Assert.assertEquals(Helpers.OK, byOwner.status());
            Assert.assertEquals(java.util.Collections.singletonList(kept), historyIds(USER_A));
            Assert.assertEquals(Helpers.NOT_FOUND, get(USER_A, removed).status());
            Assert.assertEquals("DELETED", stored(removed).getString("status"));
            Assert.assertEquals(Helpers.OK, get(VISITOR, visitors).status());
        });
    }
}
