package exceptions;

/** A request the state of the attempt does not allow: the attempt is over, or the question is answered. */
public class AttemptRefused extends RuntimeException {

    public static final String ATTEMPT_OVER = "ATTEMPT_OVER";
    public static final String ALREADY_ANSWERED = "ALREADY_ANSWERED";

    private final String code;

    public AttemptRefused(final String code, final String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
