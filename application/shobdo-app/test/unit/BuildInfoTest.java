package unit;

import org.junit.Test;
import utilities.BuildInfo;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

public class BuildInfoTest {

    private static final Instant STARTED = Instant.parse("2026-12-05T04:02:11Z");

    private static Map<String, String> env(final String... keysAndValues) {
        final Map<String, String> env = new HashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            env.put(keysAndValues[i], keysAndValues[i + 1]);
        }
        return env;
    }

    @Test
    public void valuesSetWhenTheImageWasBuilt_areReported() {
        final Map<String, String> info = BuildInfo.from(env(
            "SHOBDO_GIT_COMMIT", "e54bb91aaa",
            "SHOBDO_GIT_COMMIT_DATE", "2026-12-05T03:58:00Z",
            "SHOBDO_GIT_BRANCH", "master"), STARTED);

        assertEquals("e54bb91aaa", info.get("commit"));
        assertEquals("2026-12-05T03:58:00Z", info.get("commitDate"));
        assertEquals("master", info.get("branch"));
        assertEquals("2026-12-05T04:02:11Z", info.get("startedAt"));
        assertEquals(Arrays.asList("commit", "commitDate", "branch", "startedAt"), new ArrayList<>(info.keySet()));
    }

    @Test
    public void onRender_commitAndBranchComeFromRendersOwnVariables() {
        final Map<String, String> info = BuildInfo.from(env(
            "RENDER_GIT_COMMIT", "abc123", "RENDER_GIT_BRANCH", "master"), STARTED);

        assertEquals("abc123", info.get("commit"));
        assertEquals("master", info.get("branch"));
    }

    @Test
    public void theBuildValueWins_andABlankOneFallsBackToRender() {
        assertEquals("built", BuildInfo.from(env(
            "SHOBDO_GIT_COMMIT", "built", "RENDER_GIT_COMMIT", "render"), STARTED).get("commit"));
        // a build argument that was not passed leaves the variable set but empty
        assertEquals("render", BuildInfo.from(env(
            "SHOBDO_GIT_COMMIT", "  ", "RENDER_GIT_COMMIT", "render"), STARTED).get("commit"));
    }

    @Test
    public void whatIsNotKnown_isLeftOut() {
        final Map<String, String> info = BuildInfo.from(env("SHOBDO_GIT_COMMIT_DATE", ""), STARTED);

        assertEquals(Arrays.asList("startedAt"), new ArrayList<>(info.keySet()));
        assertFalse(BuildInfo.from(env(), null).containsKey("startedAt"));
    }

    @Test
    public void current_alwaysKnowsWhenTheServiceStarted() {
        final String startedAt = BuildInfo.current().get("startedAt");

        assertFalse(Instant.parse(startedAt).isAfter(Instant.now()));
    }
}
