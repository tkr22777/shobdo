package controllers;

import com.fasterxml.jackson.databind.JsonNode;
import common.stores.MongoStoreFactory;
import play.libs.Json;
import play.mvc.BodyParser;
import play.mvc.Controller;
import play.mvc.Result;
import utilities.JsonUtil;
import word.stores.WordStoreMongoImpl;
import wordtest.TestLogic;
import wordtest.objects.StoredTest;
import wordtest.objects.TestQuestion;
import wordtest.objects.TestSummary;
import wordtest.stores.TestStoreMongoImpl;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Supplier;

/** The test bank. Every endpoint needs ADMIN: a stored test carries its correct answers. */
public class WordTestController extends Controller {

    private final TestLogic testLogic;

    public WordTestController() {
        testLogic = new TestLogic(
            new TestStoreMongoImpl(MongoStoreFactory.getWordTestsCollection()),
            new WordStoreMongoImpl(MongoStoreFactory.getWordCollection()),
            Clock.systemUTC(),
            new Random());
    }

    @BodyParser.Of(BodyParser.Json.class)
    public Result createTest() {
        return asAdmin("createTest", () ->
            created(Json.toJson(testLogic.createTest(questionsOf(request().body().asJson())))));
    }

    @BodyParser.Of(BodyParser.Json.class)
    public Result generateTests() {
        return asAdmin("generateTests", () -> {
            final JsonNode body = request().body().asJson();
            if (body == null || !body.hasNonNull("count") || !body.get("count").isInt()) {
                throw new IllegalArgumentException("count is required");
            }
            final List<TestSummary> tests = testLogic.generate(body.get("count").asInt());
            final Map<String, Object> response = new LinkedHashMap<>();
            response.put("created", tests.size());
            response.put("tests", tests);
            return created(Json.toJson(response));
        });
    }

    public Result listTests() {
        return asAdmin("listTests", () -> ok(Json.toJson(testLogic.listTests())));
    }

    public Result getTest(final String id) {
        return asAdmin("getTest", () -> ok(Json.toJson(testLogic.getTest(id))));
    }

    @BodyParser.Of(BodyParser.Json.class)
    public Result updateTest(final String id) {
        return asAdmin("updateTest", () ->
            ok(Json.toJson(testLogic.updateTest(id, questionsOf(request().body().asJson())))));
    }

    public Result deleteTest(final String id) {
        return asAdmin("deleteTest", () -> {
            testLogic.deleteTest(id);
            return ok();
        });
    }

    private static Result asAdmin(final String endpoint, final Supplier<Result> action) {
        if (!ControllerUtils.hasMinRole("ADMIN")) {
            return forbidden(TestApiResults.error("Requires ADMIN role or above"));
        }
        return TestApiResults.run(endpoint, action);
    }

    /** Only the questions are read from the body; ids, dates and status are the server's. */
    private static List<TestQuestion> questionsOf(final JsonNode body) {
        if (body == null || !body.has("questions")) {
            throw new IllegalArgumentException("questions is required");
        }
        return ((StoredTest) JsonUtil.jNodeToObject(body, StoredTest.class)).getQuestions();
    }
}
