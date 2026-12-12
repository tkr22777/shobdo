package integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import common.stores.MongoStoreFactory;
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
import static play.test.Helpers.PUT;
import static play.test.Helpers.contentAsString;

/** The phrase endpoints, with the role set on the fake request's session. */
public class PhraseControllerTests extends WithApplication {

    private static final String PHRASES = "/api/v1/phrases";

    private final MongoCollection<Document> phrases = MongoStoreFactory.getPhrasesCollection();
    private final List<String> createdIds = new ArrayList<>();

    @After
    public void removeWhatTheTestCreated() {
        phrases.deleteMany(Filters.in("id", createdIds));
    }

    private static Http.RequestBuilder as(final String role, final Http.RequestBuilder request) {
        return request.session("userId", "USR-phrase-" + role).session("userRole", role);
    }

    private static JsonNode json(final String s) {
        return JsonUtil.jStringToJNode(s);
    }

    private static JsonNode json(final Result result) {
        return json(contentAsString(result));
    }

    private static JsonNode phraseBody(final String text, final String kind) {
        return json("{\"text\":\"" + text + "\",\"kind\":\"" + kind + "\",\"meanings\":[{\"text\":\"অর্থ\",\"source\":\"test\"}],"
            + "\"examples\":[\"উদাহরণ\"],\"sources\":[{\"name\":\"test\",\"url\":\"\",\"license\":\"\"}]}");
    }

    private String createAsAdmin(final String text, final String kind) {
        final Result result = Helpers.route(as("ADMIN", Helpers.fakeRequest(POST, PHRASES).bodyJson(phraseBody(text, kind))));
        Assert.assertEquals(Helpers.CREATED, result.status());
        final String id = json(result).get("id").asText();
        createdIds.add(id);
        return id;
    }

    @Test
    public void writes_needAdmin_readsDoNot() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final String id = createAsAdmin("পরীক্ষার বাগধারা এক", "IDIOM");
            final JsonNode body = phraseBody("পরীক্ষার বাগধারা দুই", "IDIOM");
            for (final Http.RequestBuilder r : new Http.RequestBuilder[] {
                Helpers.fakeRequest(POST, PHRASES).bodyJson(body),
                as("USER", Helpers.fakeRequest(POST, PHRASES).bodyJson(body)),
                as("REVIEWER", Helpers.fakeRequest(PUT, PHRASES + "/" + id).bodyJson(body)),
                Helpers.fakeRequest(DELETE, PHRASES + "/" + id)}) {
                Assert.assertEquals(Helpers.FORBIDDEN, Helpers.route(r).status());
            }
            Assert.assertEquals(Helpers.OK, Helpers.route(Helpers.fakeRequest(GET, PHRASES + "/" + id)).status());
        });
    }

    @Test
    public void create_get_search_withWord_update_delete() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final String idiom = createAsAdmin("পরীক্ষার কলুর বলদ", "IDIOM");
            createAsAdmin("পরীক্ষার প্রবাদ বলদ নয়", "PROVERB");

            final JsonNode got = json(Helpers.route(Helpers.fakeRequest(GET, PHRASES + "/" + idiom)));
            Assert.assertEquals("পরীক্ষার কলুর বলদ", got.get("text").asText());
            Assert.assertEquals("IDIOM", got.get("kind").asText());
            Assert.assertFalse("status is not sent", got.has("status"));

            final JsonNode found = json(Helpers.route(Helpers.fakeRequest(POST, PHRASES + "/search")
                .bodyJson(json("{\"query\":\"পরীক্ষার\",\"kind\":\"IDIOM\"}"))));
            Assert.assertEquals(1, found.size());
            Assert.assertEquals("অর্থ", found.get(0).get("meaning").asText());

            final JsonNode withWord = json(Helpers.route(Helpers.fakeRequest(POST, PHRASES + "/with-word")
                .bodyJson(json("{\"word\":\"বলদ\"}"))));
            Assert.assertEquals(2, withWord.size());

            final Result updated = Helpers.route(as("ADMIN", Helpers.fakeRequest(PUT, PHRASES + "/" + idiom)
                .bodyJson(phraseBody("পরীক্ষার কলুর বলদ", "PROVERB"))));
            Assert.assertEquals(Helpers.OK, updated.status());
            Assert.assertEquals("PROVERB", json(updated).get("kind").asText());

            Assert.assertEquals(Helpers.OK, Helpers.route(as("ADMIN", Helpers.fakeRequest(DELETE, PHRASES + "/" + idiom))).status());
            Assert.assertEquals(Helpers.NOT_FOUND, Helpers.route(Helpers.fakeRequest(GET, PHRASES + "/" + idiom)).status());
        });
    }

    @Test
    public void duplicateText_is409_badInput_is400() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            createAsAdmin("পরীক্ষার শাঁখের করাত", "IDIOM");
            final Result duplicate = Helpers.route(as("ADMIN", Helpers.fakeRequest(POST, PHRASES)
                .bodyJson(phraseBody("পরীক্ষার শাঁখের করাত", "PROVERB"))));
            Assert.assertEquals(409, duplicate.status());
            Assert.assertEquals("PHRASE_EXISTS", json(duplicate).get("code").asText());

            final Result noKind = Helpers.route(as("ADMIN", Helpers.fakeRequest(POST, PHRASES)
                .bodyJson(json("{\"text\":\"পরীক্ষা\",\"meanings\":[{\"text\":\"অর্থ\"}]}"))));
            Assert.assertEquals(Helpers.BAD_REQUEST, noKind.status());
            Assert.assertEquals("INVALID_PHRASE", json(noKind).get("code").asText());

            final Result badKind = Helpers.route(Helpers.fakeRequest(POST, PHRASES + "/search")
                .bodyJson(json("{\"query\":\"ক\",\"kind\":\"SLANG\"}")));
            Assert.assertEquals(Helpers.BAD_REQUEST, badKind.status());
        });
    }

    @Test
    public void daily_isAnIdiomByDefault_andTheSameOnEachCall() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            createAsAdmin("পরীক্ষার দিনের বাগধারা", "IDIOM");
            createAsAdmin("পরীক্ষার দিনের প্রবাদ", "PROVERB");
            final Result first = Helpers.route(Helpers.fakeRequest(GET, PHRASES + "/daily"));
            Assert.assertEquals(Helpers.OK, first.status());
            Assert.assertEquals("IDIOM", json(first).get("kind").asText());
            Assert.assertTrue(json(first).get("meanings").size() > 0);
            final Result again = Helpers.route(Helpers.fakeRequest(GET, PHRASES + "/daily?kind=IDIOM"));
            Assert.assertEquals(json(first).get("id"), json(again).get("id"));
            final Result proverb = Helpers.route(Helpers.fakeRequest(GET, PHRASES + "/daily?kind=PROVERB"));
            Assert.assertEquals("PROVERB", json(proverb).get("kind").asText());
        });
    }

    @Test
    public void random_isOfTheAskedKind() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            createAsAdmin("পরীক্ষার এলোমেলো প্রবাদ", "PROVERB");
            final Result r = Helpers.route(Helpers.fakeRequest(GET, PHRASES + "/random?kind=PROVERB"));
            Assert.assertEquals(Helpers.OK, r.status());
            Assert.assertEquals("PROVERB", json(r).get("kind").asText());
            final Result bad = Helpers.route(Helpers.fakeRequest(GET, PHRASES + "/random?kind=SLANG"));
            Assert.assertEquals(Helpers.BAD_REQUEST, bad.status());
        });
    }

    @Test
    public void count_byKind() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final long idiomsBefore = json(Helpers.route(Helpers.fakeRequest(GET, PHRASES + "/count?kind=IDIOM"))).get("count").asLong();
            createAsAdmin("পরীক্ষার গোনা বাগধারা", "IDIOM");
            final long idiomsAfter = json(Helpers.route(Helpers.fakeRequest(GET, PHRASES + "/count?kind=IDIOM"))).get("count").asLong();
            Assert.assertEquals(idiomsBefore + 1, idiomsAfter);
        });
    }
}
