package controllers;

import com.fasterxml.jackson.databind.JsonNode;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.typesafe.config.ConfigFactory;
import filters.SessionToken;
import analytics.AnalyticsEvent;
import analytics.AnalyticsStore;
import common.stores.MongoStoreFactory;
import play.libs.Json;
import play.mvc.BodyParser;
import play.mvc.Controller;
import play.mvc.Result;
import user.GoogleAudiences;
import user.IdTokenDiagnosis;
import user.UserLogic;
import user.objects.User;
import user.stores.UserStoreMongoImpl;
import utilities.ShobdoLogger;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class AuthController extends Controller {

    private static final ShobdoLogger log = new ShobdoLogger(AuthController.class);
    /** The website's Google client ID, then the mobile app's (iOS, Android) when set. */
    private static final List<String> AUDIENCES = GoogleAudiences.from(ConfigFactory.load());
    /** A request with `X-Shobdo-Client: app` gets the signed session value in the sign-in answer. */
    static final String CLIENT_HEADER = "X-Shobdo-Client";
    private static UserLogic userLogic;
    private static AnalyticsStore analyticsStore;

    public AuthController() {
        userLogic = new UserLogic(new UserStoreMongoImpl(MongoStoreFactory.getUsersCollection()));
        analyticsStore = new AnalyticsStore(MongoStoreFactory.getAnalyticsCollection());
    }

    /** Records how a sign-in ended. For a failure, `reason` says why; the token is never stored. */
    private void recordSignIn(final String event, final int status, final String reason) {
        analyticsStore.record(AnalyticsEvent.builder()
            .event(event).ts(new java.util.Date()).word(reason).status(status).build());
    }

    private static Map<String, String> failure(final String error, final String reason) {
        final Map<String, String> body = new HashMap<>();
        body.put("error", error);
        body.put("reason", reason);
        return body;
    }

    @BodyParser.Of(BodyParser.Json.class)
    public Result googleSignIn() {
        final JsonNode body = request().body().asJson();
        if (body == null || !body.has("idToken")) {
            return badRequest(Json.toJson(Collections.singletonMap("error", "idToken is required")));
        }
        final String idTokenString = body.get("idToken").asText();
        try {
            final GoogleIdTokenVerifier verifier = new GoogleIdTokenVerifier.Builder(
                new NetHttpTransport(), GsonFactory.getDefaultInstance())
                .setAudience(AUDIENCES)
                .build();
            final GoogleIdToken idToken = verifier.verify(idTokenString);
            if (idToken == null) {
                final String reason = IdTokenDiagnosis.whyRejectedForAny(
                    idTokenString, AUDIENCES, System.currentTimeMillis() / 1000);
                log.error("@AC003 Google ID token rejected, reason: " + reason);
                recordSignIn(AnalyticsEvent.SIGN_IN_FAILED, 401, reason);
                return unauthorized(Json.toJson(failure("Invalid ID token", reason)));
            }
            final GoogleIdToken.Payload payload = idToken.getPayload();
            final String googleId = payload.getSubject();
            final String email = payload.getEmail();
            final String name = (String) payload.get("name");
            final User user = userLogic.findOrCreateUser(googleId, email, name);
            session("userId", user.getId());
            session("userName", user.getName() != null ? user.getName() : "");
            session("userEmail", user.getEmail() != null ? user.getEmail() : "");
            session("userRole", user.getRole().name());
            final String sessionToken = "app".equals(request().getHeader(CLIENT_HEADER))
                ? SessionToken.of(session()) : null;
            recordSignIn(AnalyticsEvent.SIGN_IN, 200, null);
            return ok(Json.toJson(signInBody(user, sessionToken)));
        } catch (Exception ex) {
            log.error("@AC001 googleSignIn error", ex);
            final String reason = ex.getClass().getSimpleName(); // the kind of failure, no details
            recordSignIn(AnalyticsEvent.SIGN_IN_FAILED, 500, reason);
            return internalServerError(Json.toJson(failure("Authentication failed", reason)));
        }
    }

    /** The sign-in answer; `sessionToken` (the signed session cookie value) only when not null. */
    public static Map<String, String> signInBody(final User user, final String sessionToken) {
        final Map<String, String> body = new HashMap<>();
        body.put("id", user.getId());
        body.put("name", user.getName());
        body.put("email", user.getEmail());
        body.put("role", user.getRole().name());
        if (sessionToken != null) {
            body.put("sessionToken", sessionToken);
        }
        return body;
    }

    public Result logout() {
        session().clear();
        return ok();
    }

    public Result me() {
        final Optional<String> userIdOpt = Optional.ofNullable(session("userId"));
        if (!userIdOpt.isPresent()) {
            return unauthorized(Json.toJson(Collections.singletonMap("error", "Not signed in")));
        }
        final String userId = userIdOpt.get();
        try {
            // We store userId in the session; reconstruct a minimal user object for the response
            // The userId itself carries enough info (id). To return name/email we'd need a lookup.
            // Use a lightweight store lookup via googleId is not available here;
            // instead store name/email in session as well.
            final String name = session("userName");
            final String email = session("userEmail");
            final String role = session("userRole");
            final Map<String, String> responseMap = new HashMap<>();
            responseMap.put("id", userId);
            responseMap.put("name", name != null ? name : "");
            responseMap.put("email", email != null ? email : "");
            responseMap.put("role", role != null ? role : "USER");
            return ok(Json.toJson(responseMap));
        } catch (Exception ex) {
            log.error("@AC002 me error", ex);
            return internalServerError(Json.toJson(Collections.singletonMap("error", "Failed to get user")));
        }
    }
}
