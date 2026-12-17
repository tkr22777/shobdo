package user;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.List;

/**
 * Says why a Google ID token was rejected, so a failed sign-in can be diagnosed from the
 * response, the log and the analytics event. It only reads the token's claims; it never decides
 * whether a token is valid (the Google verifier does that). Pure logic: no network, no clock.
 */
public final class IdTokenDiagnosis {

    public static final String MALFORMED = "malformed";
    public static final String AUDIENCE = "audience";
    public static final String ISSUER = "issuer";
    public static final String EXPIRED = "expired";
    public static final String NOT_YET_VALID = "not_yet_valid";
    public static final String SIGNATURE = "signature";

    private static final List<String> GOOGLE_ISSUERS = Arrays.asList("accounts.google.com", "https://accounts.google.com");
    /** The verifier accepts this much difference between Google's clock and ours. */
    private static final long CLOCK_SKEW_SECONDS = 300;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private IdTokenDiagnosis() {}

    /**
     * The first claim that does not hold for a token the verifier rejected. When every claim
     * holds, the signature is what failed (or Google's keys could not be read).
     */
    public static String whyRejected(final String idToken, final String expectedAudience, final long nowSeconds) {
        return whyRejectedForAny(idToken, Collections.singletonList(expectedAudience), nowSeconds);
    }

    /** As above, with any of `expectedAudiences` accepted as audience. */
    public static String whyRejectedForAny(final String idToken, final List<String> expectedAudiences, final long nowSeconds) {
        final JsonNode claims = claims(idToken);
        if (claims == null) {
            return MALFORMED;
        }
        if (expectedAudiences.stream().noneMatch(expected -> hasAudience(claims.get("aud"), expected))) {
            return AUDIENCE;
        }
        if (!GOOGLE_ISSUERS.contains(claims.path("iss").asText())) {
            return ISSUER;
        }
        if (!claims.path("exp").isNumber() || nowSeconds > claims.get("exp").asLong() + CLOCK_SKEW_SECONDS) {
            return EXPIRED;
        }
        if (claims.path("iat").isNumber() && nowSeconds < claims.get("iat").asLong() - CLOCK_SKEW_SECONDS) {
            return NOT_YET_VALID;
        }
        return SIGNATURE;
    }

    private static boolean hasAudience(final JsonNode aud, final String expected) {
        if (aud == null || expected == null) {
            return false;
        }
        if (aud.isArray()) {
            for (final JsonNode one : aud) {
                if (expected.equals(one.asText())) {
                    return true;
                }
            }
            return false;
        }
        return expected.equals(aud.asText());
    }

    /** The claims (middle part) of a JWT, or null when the text is not a JWT. */
    private static JsonNode claims(final String idToken) {
        if (idToken == null) {
            return null;
        }
        final String[] parts = idToken.split("\\.");
        if (parts.length != 3) {
            return null;
        }
        try {
            final JsonNode claims = MAPPER.readTree(new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8));
            return claims != null && claims.isObject() ? claims : null;
        } catch (Exception e) {
            return null;
        }
    }
}
