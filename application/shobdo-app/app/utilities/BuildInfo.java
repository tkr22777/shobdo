package utilities;

import java.lang.management.ManagementFactory;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Which build is running: the git commit it was built from and when the service started.
 * The values come from environment variables set when the Docker image is built (see
 * deploy/Dockerfile); on Render the commit and branch fall back to the variables Render sets.
 */
public final class BuildInfo {

    private BuildInfo() {}

    /** The details of the running build. A detail that is not known is left out. */
    public static Map<String, String> current() {
        return from(System.getenv(), Instant.ofEpochMilli(ManagementFactory.getRuntimeMXBean().getStartTime()));
    }

    /** The same, from the given environment; separate so it can be tested. */
    public static Map<String, String> from(final Map<String, String> env, final Instant startedAt) {
        final Map<String, String> info = new LinkedHashMap<>();
        put(info, "commit", firstSet(env, "SHOBDO_GIT_COMMIT", "RENDER_GIT_COMMIT"));
        put(info, "commitDate", firstSet(env, "SHOBDO_GIT_COMMIT_DATE"));
        put(info, "branch", firstSet(env, "SHOBDO_GIT_BRANCH", "RENDER_GIT_BRANCH"));
        put(info, "startedAt", startedAt == null ? null : startedAt.toString());
        return info;
    }

    private static String firstSet(final Map<String, String> env, final String... names) {
        for (final String name : names) {
            final String value = env.get(name);
            if (value != null && value.trim().length() > 0) {
                return value.trim();
            }
        }
        return null;
    }

    private static void put(final Map<String, String> info, final String key, final String value) {
        if (value != null) {
            info.put(key, value);
        }
    }
}
