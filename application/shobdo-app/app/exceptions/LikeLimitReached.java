package exceptions;

/** The user already has as many liked words as one user may have. */
public class LikeLimitReached extends RuntimeException {

    private final int limit;

    public LikeLimitReached(final int limit) {
        super("Like limit reached: " + limit);
        this.limit = limit;
    }

    public int getLimit() {
        return limit;
    }
}
