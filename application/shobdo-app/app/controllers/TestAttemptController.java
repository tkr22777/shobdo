package controllers;

import com.fasterxml.jackson.databind.JsonNode;
import common.stores.MongoStoreFactory;
import play.libs.Json;
import play.mvc.BodyParser;
import play.mvc.Controller;
import play.mvc.Result;
import testattempt.AttemptLogic;
import testattempt.stores.AttemptStoreMongoImpl;
import word.stores.WordStoreMongoImpl;
import wordtest.TestLogic;
import wordtest.stores.TestStoreMongoImpl;

import java.time.Clock;
import java.util.Random;

/**
 * Playing a test. Anyone may play; the signed-in user (session "userId") owns the attempt and
 * gets a history, a visitor's attempt is reachable only by its id.
 */
public class TestAttemptController extends Controller {

    private final AttemptLogic attemptLogic;

    public TestAttemptController() {
        final Clock clock = Clock.systemUTC();
        final TestLogic testLogic = new TestLogic(
            new TestStoreMongoImpl(MongoStoreFactory.getWordTestsCollection()),
            new WordStoreMongoImpl(MongoStoreFactory.getWordCollection()),
            clock,
            new Random());
        attemptLogic = new AttemptLogic(
            new AttemptStoreMongoImpl(MongoStoreFactory.getWordTestAttemptsCollection()), testLogic, clock);
    }

    public Result startAttempt() {
        return TestApiResults.run("startAttempt", () ->
            created(Json.toJson(attemptLogic.start(session("userId")))));
    }

    @BodyParser.Of(BodyParser.Json.class)
    public Result answer(final String id) {
        return TestApiResults.run("answer", () -> {
            final JsonNode body = request().body().asJson();
            if (body == null || !body.hasNonNull("questionId") || !body.hasNonNull("optionId")) {
                throw new IllegalArgumentException("questionId and optionId are required");
            }
            return ok(Json.toJson(attemptLogic.answer(
                id, session("userId"), body.get("questionId").asText(), body.get("optionId").asText())));
        });
    }

    public Result finishAttempt(final String id) {
        return TestApiResults.run("finishAttempt", () ->
            ok(Json.toJson(attemptLogic.finish(id, session("userId")))));
    }

    public Result getAttempt(final String id) {
        return TestApiResults.run("getAttempt", () ->
            ok(Json.toJson(attemptLogic.get(id, session("userId")))));
    }

    public Result listMyAttempts() {
        final String userId = session("userId");
        if (userId == null) {
            return unauthorized(TestApiResults.error("Unauthorized"));
        }
        return TestApiResults.run("listMyAttempts", () -> ok(Json.toJson(attemptLogic.listMine(userId))));
    }

    public Result deleteAttempt(final String id) {
        final String userId = session("userId");
        if (userId == null) {
            return unauthorized(TestApiResults.error("Unauthorized"));
        }
        return TestApiResults.run("deleteAttempt", () -> {
            attemptLogic.delete(id, userId);
            return ok();
        });
    }
}
