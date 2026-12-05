package unit;

import org.junit.Test;
import user.IdTokenDiagnosis;

import java.util.Base64;

import static org.junit.Assert.assertEquals;

public class IdTokenDiagnosisTest {

    private static final String CLIENT_ID = "123-abc.apps.googleusercontent.com";
    private static final long NOW = 1_800_000_000L;

    private static String part(final String json) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes());
    }

    private static String token(final String claimsJson) {
        return part("{\"alg\":\"RS256\"}") + "." + part(claimsJson) + ".c2ln";
    }

    private static String claims(final String aud, final String iss, final long iat, final long exp) {
        return "{\"aud\":" + aud + ",\"iss\":\"" + iss + "\",\"iat\":" + iat + ",\"exp\":" + exp + ",\"sub\":\"1\"}";
    }

    private static String goodClaims() {
        return claims("\"" + CLIENT_ID + "\"", "https://accounts.google.com", NOW - 10, NOW + 3600);
    }

    private static String why(final String idToken) {
        return IdTokenDiagnosis.whyRejected(idToken, CLIENT_ID, NOW);
    }

    @Test
    public void everyClaimHolds_soTheSignatureIsWhatFailed() {
        assertEquals(IdTokenDiagnosis.SIGNATURE, why(token(goodClaims())));
    }

    @Test
    public void tokenForAnotherClient_isAnAudienceProblem() {
        assertEquals(IdTokenDiagnosis.AUDIENCE,
            why(token(claims("\"other.apps.googleusercontent.com\"", "https://accounts.google.com", NOW, NOW + 3600))));
    }

    @Test
    public void audienceGivenAsAList_matchesWhenOurClientIsInIt() {
        assertEquals(IdTokenDiagnosis.SIGNATURE,
            why(token(claims("[\"x\",\"" + CLIENT_ID + "\"]", "accounts.google.com", NOW, NOW + 3600))));
        assertEquals(IdTokenDiagnosis.AUDIENCE,
            why(token(claims("[\"x\",\"y\"]", "accounts.google.com", NOW, NOW + 3600))));
    }

    @Test
    public void noAudienceAtAll_orNoClientIdConfigured_isAnAudienceProblem() {
        assertEquals(IdTokenDiagnosis.AUDIENCE, why(token("{\"iss\":\"accounts.google.com\",\"exp\":" + (NOW + 60) + "}")));
        assertEquals(IdTokenDiagnosis.AUDIENCE, IdTokenDiagnosis.whyRejected(token(goodClaims()), null, NOW));
    }

    @Test
    public void tokenNotIssuedByGoogle_isAnIssuerProblem() {
        assertEquals(IdTokenDiagnosis.ISSUER,
            why(token(claims("\"" + CLIENT_ID + "\"", "https://evil.example", NOW, NOW + 3600))));
    }

    @Test
    public void bothGoogleIssuerSpellingsAreAccepted() {
        assertEquals(IdTokenDiagnosis.SIGNATURE,
            why(token(claims("\"" + CLIENT_ID + "\"", "accounts.google.com", NOW, NOW + 3600))));
    }

    @Test
    public void expiredToken_isReportedAsExpired_withFiveMinutesOfTolerance() {
        assertEquals(IdTokenDiagnosis.EXPIRED,
            why(token(claims("\"" + CLIENT_ID + "\"", "accounts.google.com", NOW - 4000, NOW - 301))));
        assertEquals(IdTokenDiagnosis.SIGNATURE,
            why(token(claims("\"" + CLIENT_ID + "\"", "accounts.google.com", NOW - 4000, NOW - 300))));
    }

    @Test
    public void tokenWithoutAnExpiry_isReportedAsExpired() {
        assertEquals(IdTokenDiagnosis.EXPIRED,
            why(token("{\"aud\":\"" + CLIENT_ID + "\",\"iss\":\"accounts.google.com\"}")));
    }

    @Test
    public void tokenIssuedInTheFuture_isNotYetValid_withFiveMinutesOfTolerance() {
        assertEquals(IdTokenDiagnosis.NOT_YET_VALID,
            why(token(claims("\"" + CLIENT_ID + "\"", "accounts.google.com", NOW + 301, NOW + 3600))));
        assertEquals(IdTokenDiagnosis.SIGNATURE,
            why(token(claims("\"" + CLIENT_ID + "\"", "accounts.google.com", NOW + 300, NOW + 3600))));
    }

    @Test
    public void textThatIsNotAToken_isMalformed() {
        assertEquals(IdTokenDiagnosis.MALFORMED, why(null));
        assertEquals(IdTokenDiagnosis.MALFORMED, why("not-a-real-token"));
        assertEquals(IdTokenDiagnosis.MALFORMED, why("a.b"));
        assertEquals(IdTokenDiagnosis.MALFORMED, why("a.!!!.c"));
        assertEquals(IdTokenDiagnosis.MALFORMED, why(part("{}") + "." + part("[1,2]") + ".c2ln"));
    }

    @Test
    public void theFirstFailingClaimIsReported_audienceBeforeTheRest() {
        assertEquals(IdTokenDiagnosis.AUDIENCE,
            why(token(claims("\"other\"", "https://evil.example", NOW - 9000, NOW - 9000))));
    }
}
