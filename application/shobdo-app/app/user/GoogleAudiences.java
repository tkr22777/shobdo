package user;

import com.typesafe.config.Config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** The Google client IDs a sign-in ID token may be issued for: the website's, then the mobile app's. */
public final class GoogleAudiences {

    private GoogleAudiences() {}

    /** `shobdo.google.clientId` and `shobdo.google.appClientIds`, trimmed, without blanks and repeats. */
    public static List<String> from(final Config config) {
        final Set<String> ids = new LinkedHashSet<>();
        add(ids, config.getString("shobdo.google.clientId"));
        if (config.hasPath("shobdo.google.appClientIds")) {
            for (final String id : config.getStringList("shobdo.google.appClientIds")) {
                add(ids, id);
            }
        }
        return Collections.unmodifiableList(new ArrayList<>(ids));
    }

    private static void add(final Set<String> ids, final String id) {
        if (id != null && !id.trim().isEmpty()) {
            ids.add(id.trim());
        }
    }
}
