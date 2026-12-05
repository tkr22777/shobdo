package integration;

import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import com.typesafe.config.ConfigFactory;
import common.stores.MongoStoreFactory;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Ignore;
import org.junit.Test;
import play.mvc.Result;
import play.test.Helpers;
import play.test.WithServer;
import utilities.ShobdoLogger;
import utilities.TestUtil;
import word.caches.WordCache;
import word.WordLogic;
import word.stores.WordStoreMongoImpl;
import word.objects.Word;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

public class ApplicationTest extends WithServer {

    ShobdoLogger log;

    @Before
    public void setup() {
        log = new ShobdoLogger(ApplicationTest.class);
    }

    @Test
    public void rootRouteTest() {
        Helpers.running(Helpers.fakeApplication(), () -> {
                Result result = Helpers.route(Helpers.fakeRequest(Helpers.GET, "/api/v1"));
                Assert.assertEquals(Helpers.OK, result.status());
                Assert.assertEquals("বাংলা অভিধান এ স্বাগতম!", Helpers.contentAsString(result));
            }
        );
    }

    @Test
    public void health_reportsOkAndWhenTheServiceStarted() {
        Helpers.running(Helpers.fakeApplication(), () -> {
                Result result = Helpers.route(Helpers.fakeRequest(Helpers.GET, "/api/v1/health"));
                Assert.assertEquals(Helpers.OK, result.status());
                com.fasterxml.jackson.databind.JsonNode health = play.libs.Json.parse(Helpers.contentAsString(result));
                Assert.assertEquals("OK", health.get("status").asText());
                Assert.assertFalse(java.time.Instant.parse(health.get("startedAt").asText()).isAfter(java.time.Instant.now()));
            }
        );
    }

    private static String jwtPart(String json) {
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes());
    }

    @Test
    public void googleSignIn_tokenForAnotherClient_isRefusedWithTheReason() {
        // the audience is checked before the signature, so this needs no network
        String token = jwtPart("{\"alg\":\"RS256\",\"kid\":\"x\"}") + "."
            + jwtPart("{\"iss\":\"https://accounts.google.com\",\"aud\":\"someone-else\",\"sub\":\"1\",\"exp\":9999999999}") + ".c2ln";
        Helpers.running(Helpers.fakeApplication(), () -> {
                Result result = Helpers.route(Helpers.fakeRequest(Helpers.POST, "/api/v1/auth/google")
                    .bodyJson(play.libs.Json.newObject().put("idToken", token)));
                Assert.assertEquals(Helpers.UNAUTHORIZED, result.status());
                com.fasterxml.jackson.databind.JsonNode body = play.libs.Json.parse(Helpers.contentAsString(result));
                Assert.assertEquals("Invalid ID token", body.get("error").asText());
                Assert.assertEquals("audience", body.get("reason").asText());
                Assert.assertNull(result.session().get("userId"));
            }
        );
    }

    @Test
    public void testConfig() {
        Assert.assertEquals("27017",
            ConfigFactory.load().getString("shobdo.mongodb.port"));
        Assert.assertEquals("Dictionary",
            ConfigFactory.load().getString("shobdo.mongodb.database.dbname"));
        Assert.assertEquals("Words",
            ConfigFactory.load().getString("shobdo.mongodb.database.collection.words"));
        Assert.assertEquals("UserRequests",
            ConfigFactory.load().getString("shobdo.mongodb.database.collection.userrequests"));
    }

}
