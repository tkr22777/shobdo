package exceptions;

/** A phrase that cannot be stored as sent; the code tells the client which case it is. */
public class PhraseRefused extends RuntimeException {

    /* The text, kind or meanings are missing or not valid */
    public static final String INVALID_PHRASE = "INVALID_PHRASE";
    /* An ACTIVE phrase with the same text exists */
    public static final String PHRASE_EXISTS = "PHRASE_EXISTS";

    private final String code;

    public PhraseRefused(final String code, final String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
