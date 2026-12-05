package exceptions;

/** A new-word suggestion that is not accepted; the code tells the frontend which case it is. */
public class SuggestionRefused extends RuntimeException {

    /* The spelling is empty or has letters of a foreign script */
    public static final String INVALID_SPELLING = "INVALID_SPELLING";
    /* The word is already an entry of the dictionary */
    public static final String WORD_EXISTS = "WORD_EXISTS";
    /* The same word is already waiting for a reviewer */
    public static final String ALREADY_SUGGESTED = "ALREADY_SUGGESTED";

    private final String code;

    public SuggestionRefused(final String code, final String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
