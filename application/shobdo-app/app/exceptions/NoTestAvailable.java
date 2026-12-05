package exceptions;

/** The test bank is empty, so no attempt can be started yet. */
public class NoTestAvailable extends RuntimeException {

    public NoTestAvailable(final String message) {
        super(message);
    }
}
