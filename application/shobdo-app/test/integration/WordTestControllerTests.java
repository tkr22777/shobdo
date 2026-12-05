package integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import common.stores.MongoStoreFactory;
import org.bson.Document;
import org.junit.After;
import org.junit.Assert;
import org.junit.Test;
import play.libs.Json;
import play.mvc.Http;
import play.mvc.Result;
import play.test.Helpers;
import play.test.WithApplication;
import unit.WordTestFixtures;
import utilities.JsonUtil;
import word.objects.Word;
import wordtest.objects.TestQuestion;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static play.test.Helpers.DELETE;
import static play.test.Helpers.GET;
import static play.test.Helpers.POST;
import static play.test.Helpers.PUT;
import static play.test.Helpers.contentAsString;

/** The test bank endpoints, with the role set on the fake request's session. */
public class WordTestControllerTests extends WithApplication {

    private static final String TESTS = "/api/v1/tests";

    private final MongoCollection<Document> tests = MongoStoreFactory.getWordTestsCollection();
    private final MongoCollection<Document> words = MongoStoreFactory.getWordCollection();
    private final List<String> createdTestIds = new ArrayList<>();
    private final List<String> createdWordIds = new ArrayList<>();

    @After
    public void removeWhatTheTestCreated() {
        tests.deleteMany(Filters.in("id", createdTestIds));
        words.deleteMany(Filters.in("id", createdWordIds));
    }

    private static Http.RequestBuilder as(final String role, final Http.RequestBuilder request) {
        return request.session("userId", "USR-word-test-" + role).session("userRole", role);
    }

    private static JsonNode body(final List<TestQuestion> questions) {
        final ObjectNode body = Json.newObject();
        body.set("questions", JsonUtil.objectToJNode(questions));
        return body;
    }

    private static JsonNode json(final Result result) {
        return JsonUtil.jStringToJNode(contentAsString(result));
    }

    private String createTestAsAdmin() {
        final Result result = Helpers.route(
            as("ADMIN", Helpers.fakeRequest(POST, TESTS).bodyJson(body(WordTestFixtures.questions(40)))));
        Assert.assertEquals(Helpers.CREATED, result.status());
        final String id = json(result).get("id").asText();
        createdTestIds.add(id);
        return id;
    }

    @Test
    public void everyEndpoint_notSignedInOrBelowAdmin_isForbidden() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final String id = createTestAsAdmin();
            final JsonNode validBody = body(WordTestFixtures.questions(40));
            final JsonNode count = JsonUtil.jStringToJNode("{\"count\":1}");
            final long before = tests.countDocuments();

            final List<Result> results = new ArrayList<>();
            results.add(Helpers.route(Helpers.fakeRequest(POST, TESTS).bodyJson(validBody)));
            results.add(Helpers.route(Helpers.fakeRequest(POST, TESTS + "/generate").bodyJson(count)));
            results.add(Helpers.route(Helpers.fakeRequest(GET, TESTS)));
            results.add(Helpers.route(Helpers.fakeRequest(GET, TESTS + "/" + id)));
            results.add(Helpers.route(Helpers.fakeRequest(PUT, TESTS + "/" + id).bodyJson(validBody)));
            results.add(Helpers.route(Helpers.fakeRequest(DELETE, TESTS + "/" + id)));
            for (final String role : new String[] {"USER", "REVIEWER"}) {
                results.add(Helpers.route(as(role, Helpers.fakeRequest(POST, TESTS).bodyJson(validBody))));
                results.add(Helpers.route(as(role, Helpers.fakeRequest(POST, TESTS + "/generate").bodyJson(count))));
                results.add(Helpers.route(as(role, Helpers.fakeRequest(GET, TESTS))));
                results.add(Helpers.route(as(role, Helpers.fakeRequest(GET, TESTS + "/" + id))));
                results.add(Helpers.route(as(role, Helpers.fakeRequest(PUT, TESTS + "/" + id).bodyJson(validBody))));
                results.add(Helpers.route(as(role, Helpers.fakeRequest(DELETE, TESTS + "/" + id))));
            }

            for (final Result result : results) {
                Assert.assertEquals(Helpers.FORBIDDEN, result.status());
                Assert.assertFalse(contentAsString(result).contains("correctOptionId"));
            }
            Assert.assertEquals(before, tests.countDocuments());
            // still there and unchanged
            Assert.assertEquals(Helpers.OK,
                Helpers.route(as("ADMIN", Helpers.fakeRequest(GET, TESTS + "/" + id))).status());
        });
    }

    @Test
    public void createThenGet_asAdmin_returnsTheTestWithItsAnswers() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final String id = createTestAsAdmin();

            final Result result = Helpers.route(as("ADMIN", Helpers.fakeRequest(GET, TESTS + "/" + id)));

            Assert.assertEquals(Helpers.OK, result.status());
            final JsonNode test = json(result);
            Assert.assertTrue(id.startsWith("WT-"));
            Assert.assertEquals(id, test.get("id").asText());
            Assert.assertTrue(test.get("createdAt").asLong() > 0);
            Assert.assertEquals(40, test.get("questions").size());
            final JsonNode first = test.get("questions").get(0);
            Assert.assertEquals("Q1", first.get("id").asText());
            Assert.assertEquals(WordTestFixtures.spelling(1), first.get("spelling").asText());
            Assert.assertEquals(WordTestFixtures.correctOptionId(1), first.get("correctOptionId").asText());
            Assert.assertEquals(4, first.get("options").size());
            Assert.assertEquals("A", first.get("options").get(0).get("id").asText());
            Assert.assertEquals(WordTestFixtures.meaningText(4), first.get("options").get(0).get("text").asText());
            // the soft-delete field is the server's business
            Assert.assertFalse(test.has("status"));
        });
    }

    @Test
    public void create_invalidBodies_areBadRequests() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final long before = tests.countDocuments();
            final List<TestQuestion> noCorrectOption = WordTestFixtures.questions(40);
            noCorrectOption.get(3).setCorrectOptionId("E");

            final List<Result> results = new ArrayList<>();
            results.add(Helpers.route(as("ADMIN",
                Helpers.fakeRequest(POST, TESTS).bodyJson(body(WordTestFixtures.questions(39))))));
            results.add(Helpers.route(as("ADMIN", Helpers.fakeRequest(POST, TESTS).bodyJson(body(noCorrectOption)))));
            results.add(Helpers.route(as("ADMIN",
                Helpers.fakeRequest(POST, TESTS).bodyJson(JsonUtil.jStringToJNode("{}")))));
            results.add(Helpers.route(as("ADMIN",
                Helpers.fakeRequest(POST, TESTS).bodyJson(JsonUtil.jStringToJNode("{\"questions\":\"none\"}")))));

            for (final Result result : results) {
                Assert.assertEquals(Helpers.BAD_REQUEST, result.status());
            }
            Assert.assertEquals(before, tests.countDocuments());
        });
    }

    @Test
    public void list_asAdmin_showsSummariesWithoutQuestions() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final String id = createTestAsAdmin();

            final Result result = Helpers.route(as("ADMIN", Helpers.fakeRequest(GET, TESTS)));

            Assert.assertEquals(Helpers.OK, result.status());
            Assert.assertFalse(contentAsString(result).contains("correctOptionId"));
            JsonNode mine = null;
            for (final JsonNode summary : json(result)) {
                if (summary.get("id").asText().equals(id)) {
                    mine = summary;
                }
            }
            Assert.assertNotNull(mine);
            Assert.assertEquals(40, mine.get("questionCount").asInt());
            Assert.assertTrue(mine.get("createdAt").asLong() > 0);
        });
    }

    @Test
    public void update_asAdmin_replacesTheQuestions() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final String id = createTestAsAdmin();
            final List<TestQuestion> changed = WordTestFixtures.questions(40);
            changed.get(0).setSpelling("নতুন");
            changed.get(0).setCorrectOptionId("D");

            final Result result = Helpers.route(
                as("ADMIN", Helpers.fakeRequest(PUT, TESTS + "/" + id).bodyJson(body(changed))));

            Assert.assertEquals(Helpers.OK, result.status());
            final JsonNode stored = json(Helpers.route(as("ADMIN", Helpers.fakeRequest(GET, TESTS + "/" + id))));
            Assert.assertEquals(id, stored.get("id").asText());
            Assert.assertEquals("নতুন", stored.get("questions").get(0).get("spelling").asText());
            Assert.assertEquals("D", stored.get("questions").get(0).get("correctOptionId").asText());
        });
    }

    @Test
    public void update_invalidBodyOrUnknownTest_changesNothing() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final String id = createTestAsAdmin();

            final Result invalid = Helpers.route(as("ADMIN",
                Helpers.fakeRequest(PUT, TESTS + "/" + id).bodyJson(body(WordTestFixtures.questions(2)))));
            final Result unknown = Helpers.route(as("ADMIN",
                Helpers.fakeRequest(PUT, TESTS + "/WT-no-such-test").bodyJson(body(WordTestFixtures.questions(40)))));

            Assert.assertEquals(Helpers.BAD_REQUEST, invalid.status());
            Assert.assertEquals(Helpers.NOT_FOUND, unknown.status());
            final JsonNode stored = json(Helpers.route(as("ADMIN", Helpers.fakeRequest(GET, TESTS + "/" + id))));
            Assert.assertEquals(40, stored.get("questions").size());
        });
    }

    @Test
    public void delete_asAdmin_testIsGoneFromReadsButKeptInTheDatabase() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final String id = createTestAsAdmin();

            final Result result = Helpers.route(as("ADMIN", Helpers.fakeRequest(DELETE, TESTS + "/" + id)));

            Assert.assertEquals(Helpers.OK, result.status());
            Assert.assertEquals(Helpers.NOT_FOUND,
                Helpers.route(as("ADMIN", Helpers.fakeRequest(GET, TESTS + "/" + id))).status());
            Assert.assertFalse(contentAsString(Helpers.route(as("ADMIN", Helpers.fakeRequest(GET, TESTS)))).contains(id));
            Assert.assertEquals("DELETED", tests.find(Filters.eq("id", id)).first().getString("status"));
            // deleting again: there is nothing to delete
            Assert.assertEquals(Helpers.NOT_FOUND,
                Helpers.route(as("ADMIN", Helpers.fakeRequest(DELETE, TESTS + "/" + id))).status());
        });
    }

    @Test
    public void get_unknownTest_isNotFound() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final Result result = Helpers.route(as("ADMIN", Helpers.fakeRequest(GET, TESTS + "/WT-no-such-test")));

            Assert.assertEquals(Helpers.NOT_FOUND, result.status());
        });
    }

    @Test
    public void generate_asAdmin_storesTestsBuiltFromTheWordsInTheDatabase() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final Set<String> spellings = new HashSet<>();
            final List<Document> documents = new ArrayList<>();
            for (final Word word : WordTestFixtures.usableWords(120)) {
                word.setId("WD-word-test-it-" + word.getId());
                createdWordIds.add(word.getId());
                spellings.add(word.getSpelling());
                documents.add(word.toDocument());
            }
            words.insertMany(documents);

            final Result result = Helpers.route(as("ADMIN",
                Helpers.fakeRequest(POST, TESTS + "/generate").bodyJson(JsonUtil.jStringToJNode("{\"count\":2}"))));

            Assert.assertEquals(Helpers.CREATED, result.status());
            final JsonNode response = json(result);
            response.get("tests").forEach(summary -> createdTestIds.add(summary.get("id").asText()));
            Assert.assertEquals(2, response.get("created").asInt());
            Assert.assertEquals(2, response.get("tests").size());
            Assert.assertFalse(contentAsString(result).contains("correctOptionId"));
            for (final String id : createdTestIds) {
                final JsonNode test = json(Helpers.route(as("ADMIN", Helpers.fakeRequest(GET, TESTS + "/" + id))));
                Assert.assertEquals(40, test.get("questions").size());
                for (final JsonNode question : test.get("questions")) {
                    Assert.assertTrue(spellings.contains(question.get("spelling").asText()));
                    Assert.assertEquals(4, question.get("options").size());
                    Assert.assertTrue(question.get("correctOptionId").asText().matches("[A-D]"));
                }
            }
        });
    }

    @Test
    public void generate_missingOrBadCount_isBadRequest() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final long before = tests.countDocuments();

            for (final String body : new String[] {"{}", "{\"count\":0}", "{\"count\":51}", "{\"count\":\"two\"}"}) {
                final Result result = Helpers.route(as("ADMIN",
                    Helpers.fakeRequest(POST, TESTS + "/generate").bodyJson(JsonUtil.jStringToJNode(body))));
                Assert.assertEquals(body, Helpers.BAD_REQUEST, result.status());
            }
            Assert.assertEquals(before, tests.countDocuments());
        });
    }
}
