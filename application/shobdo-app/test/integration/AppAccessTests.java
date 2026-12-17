package integration;

import com.fasterxml.jackson.databind.JsonNode;
import filters.SessionToken;
import org.junit.Assert;
import org.junit.Test;
import play.mvc.Http;
import play.mvc.Result;
import play.test.Helpers;
import play.test.WithApplication;
import utilities.JsonUtil;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static play.test.Helpers.GET;
import static play.test.Helpers.contentAsString;

/** The mobile app: CORS for its origins only, and the session sent as the X-Shobdo-Session header. */
public class AppAccessTests extends WithApplication {

    private static final String ALLOW_ORIGIN = "Access-Control-Allow-Origin";

    private static Result preflight(final String origin) {
        return Helpers.route(Helpers.fakeRequest("OPTIONS", "/api/v1/words/random")
            .header("Origin", origin)
            .header("Access-Control-Request-Method", "POST")
            .header("Access-Control-Request-Headers", "content-type, x-shobdo-session, x-shobdo-client"));
    }

    private static Map<String, String> session(final String role) {
        final Map<String, String> s = new HashMap<>();
        s.put("userId", "USR-app-" + role);
        s.put("userName", "অ্যাপ ব্যবহারকারী");
        s.put("userEmail", "app@example.com");
        s.put("userRole", role);
        return s;
    }

    private static Result me(final Http.RequestBuilder request) {
        return Helpers.route(request);
    }

    private static Http.RequestBuilder meRequest() {
        return Helpers.fakeRequest(GET, "/api/v1/auth/me");
    }

    private static Http.RequestBuilder withSession(final Http.RequestBuilder request, final Map<String, String> s) {
        s.forEach(request::session);
        return request;
    }

    private static JsonNode json(final Result result) {
        return JsonUtil.jStringToJNode(contentAsString(result));
    }

    @Test
    public void preflight_fromTheAppOrigins_isAllowed() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            for (final String origin : new String[] {"capacitor://localhost", "https://localhost"}) {
                final Result result = preflight(origin);
                Assert.assertEquals(origin, Helpers.OK, result.status());
                Assert.assertEquals(Optional.of(origin), result.header(ALLOW_ORIGIN));
            }
        });
    }

    @Test
    public void preflight_fromAnotherOrigin_isNotAllowed() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            Assert.assertEquals(Optional.empty(), preflight("https://evil.example").header(ALLOW_ORIGIN));
        });
    }

    @Test
    public void webRequestWithItsOwnOrigin_isUnaffected() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final Result result = me(withSession(meRequest().header("Origin", "https://www.shobdo.info"), session("USER")));
            Assert.assertEquals(Helpers.OK, result.status());
            Assert.assertEquals(Optional.empty(), result.header(ALLOW_ORIGIN));
        });
    }

    @Test
    public void sessionHeader_givesTheSameIdentityAsTheCookie() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final Map<String, String> s = session("REVIEWER");
            final Result byCookie = me(withSession(meRequest(), s));
            final Result byHeader = me(meRequest()
                .header("Origin", "capacitor://localhost")
                .header("X-Shobdo-Session", SessionToken.of(s)));
            Assert.assertEquals(Helpers.OK, byHeader.status());
            Assert.assertEquals(json(byCookie), json(byHeader));
            Assert.assertEquals("REVIEWER", json(byHeader).get("role").asText());
            Assert.assertEquals(Optional.of("capacitor://localhost"), byHeader.header(ALLOW_ORIGIN));
        });
    }

    @Test
    public void sessionHeader_tamperedOrUnsigned_isNotSignedIn() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final String token = SessionToken.of(session("USER"));
            final String tampered = token.replace("userRole=USER", "userRole=ADMIN");
            Assert.assertNotEquals(token, tampered);
            final String unsigned = token.substring(token.indexOf('-') + 1);
            for (final String value : new String[] {tampered, unsigned, "garbage"}) {
                final Result result = me(meRequest().header("X-Shobdo-Session", value));
                Assert.assertEquals(value, Helpers.UNAUTHORIZED, result.status());
            }
        });
    }

    @Test
    public void sessionCookie_winsOverTheHeader() {
        Helpers.running(Helpers.fakeApplication(), () -> {
            final Result result = me(withSession(meRequest(), session("USER"))
                .header("X-Shobdo-Session", SessionToken.of(session("ADMIN"))));
            Assert.assertEquals("USER", json(result).get("role").asText());
        });
    }
}
