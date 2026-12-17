package filters;

import play.http.HttpFilters;
import play.mvc.EssentialFilter;

import javax.inject.Inject;

/** The filters of every request: the session header first, then CORS for the mobile app. */
public class AppFilters implements HttpFilters {

    private final EssentialFilter[] filters;

    @Inject
    public AppFilters(final SessionHeaderFilter sessionHeader, final AppCorsFilter cors) {
        filters = new EssentialFilter[] {sessionHeader.asJava(), cors.asJava()};
    }

    @Override
    public EssentialFilter[] filters() {
        return filters;
    }
}
