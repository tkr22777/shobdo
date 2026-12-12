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

/** Every word write needs ADMIN: a visitor, a USER and a REVIEWER are refused and nothing changes. */
public class WordWriteAccessTests extends WithApplication {

    private final MongoCollection<Document> words = MongoStoreFactory.getWordCollection();
    private final List<String> createdIds = new ArrayList<>();

    @After
    public void removeWhatTheTestCreated() {
        words.deleteMany(Filters.in("id", createdIds));
    }

    private static Http.RequestBuilder as(final String role, final Http.RequestBuilder request) {
        return role == null ? request : request.session("userId", "USR-access-" + role).session("userRole", role);
    }

    private static JsonNode json(final String s) {
        return JsonUtil.jStringToJNode(s);
    }

    @Test
    public void everyWordWrite_belowAdmin_isForbiddenAndChangesNothing() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final Result created = Helpers.route(as("ADMIN", Helpers.fakeRequest(POST, "/api/v1/words")
                .bodyJson(json("{\"spelling\":\"প্রবেশাধিকারপরীক্ষা\"}"))));
            Assert.assertEquals(Helpers.CREATED, created.status());
            final String id = json(contentAsString(created)).get("id").asText();
            createdIds.add(id);
            final String meaning = "/api/v1/words/" + id + "/meanings/MNG-x";
            final JsonNode word = json("{\"spelling\":\"অন্যবানান\"}");
            final JsonNode meaningBody = json("{\"text\":\"অর্থ\"}");

            for (final String role : new String[] {null, "USER", "REVIEWER"}) {
                final Http.RequestBuilder[] writes = {
                    Helpers.fakeRequest(POST, "/api/v1/words").bodyJson(word),
                    Helpers.fakeRequest(PUT, "/api/v1/words/" + id).bodyJson(word),
                    Helpers.fakeRequest(DELETE, "/api/v1/words/" + id),
                    Helpers.fakeRequest(POST, "/api/v1/words/" + id + "/meanings").bodyJson(meaningBody),
                    Helpers.fakeRequest(PUT, meaning).bodyJson(meaningBody),
                    Helpers.fakeRequest(DELETE, meaning),
                    Helpers.fakeRequest(POST, meaning + "/antonym/add").bodyJson(json("{\"antonym\":\"ক\"}")),
                    Helpers.fakeRequest(POST, meaning + "/antonym/remove").bodyJson(json("{\"antonym\":\"ক\"}")),
                    Helpers.fakeRequest(POST, meaning + "/synonym/add").bodyJson(json("{\"synonym\":\"ক\"}")),
                    Helpers.fakeRequest(POST, meaning + "/synonym/remove").bodyJson(json("{\"synonym\":\"ক\"}")),
                };
                for (final Http.RequestBuilder write : writes) {
                    Assert.assertEquals("role " + role, Helpers.FORBIDDEN, Helpers.route(as(role, write)).status());
                }
            }

            final Result after = Helpers.route(Helpers.fakeRequest(GET, "/api/v1/words/" + id));
            Assert.assertEquals(Helpers.OK, after.status());
            Assert.assertEquals("প্রবেশাধিকারপরীক্ষা", json(contentAsString(after)).get("spelling").asText());
            Assert.assertEquals(0, words.countDocuments(Filters.eq("spelling", "অন্যবানান")));
        });
    }
}
