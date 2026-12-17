package unit;

import com.typesafe.config.Config;
import com.typesafe.config.ConfigFactory;
import controllers.AuthController;
import org.junit.Test;
import user.GoogleAudiences;
import user.objects.User;
import user.objects.UserRole;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

/** Google audiences for the website and the mobile app, and the session token in the sign-in answer. */
public class AppSignInTest {

    private static Config config(final String text) {
        return ConfigFactory.parseString(text).resolve();
    }

    private static final String APP_IDS =
        "appClientIds = []\nappClientIds += ${?IOS}\nappClientIds += ${?ANDROID}\n";

    @Test
    public void audiences_withoutAppIds_areOnlyTheWebsites() {
        assertEquals(Collections.singletonList("web"),
            GoogleAudiences.from(config("shobdo.google { clientId = web\n" + APP_IDS + "}")));
    }

    @Test
    public void audiences_withAppIds_comeAfterTheWebsites() {
        final Config c = config("IOS = \" ios \"\nANDROID = android\nshobdo.google { clientId = web\n" + APP_IDS + "}");
        assertEquals(Arrays.asList("web", "ios", "android"), GoogleAudiences.from(c));
    }

    @Test
    public void audiences_dropBlanksAndRepeats() {
        final Config c = config("IOS = \"\"\nANDROID = web\nshobdo.google { clientId = web\n" + APP_IDS + "}");
        assertEquals(Collections.singletonList("web"), GoogleAudiences.from(c));
    }

    @Test
    public void audiences_withoutTheAppSetting_areOnlyTheWebsites() {
        assertEquals(Collections.singletonList("web"), GoogleAudiences.from(config("shobdo.google.clientId = web")));
    }

    private static final User USER = User.builder().id("USR-1").name("নাম").email("a@b.c").role(UserRole.REVIEWER).build();

    @Test
    public void signInBody_withoutToken_isUnchanged() {
        final Map<String, String> body = AuthController.signInBody(USER, null);
        assertFalse(body.containsKey("sessionToken"));
        assertEquals("REVIEWER", body.get("role"));
        assertEquals(4, body.size());
    }

    @Test
    public void signInBody_withToken_carriesIt() {
        assertEquals("signed-value", AuthController.signInBody(USER, "signed-value").get("sessionToken"));
    }
}
