package utilities;

public final class Constants {

    private Constants() {}

    /** Words a search returns. */
    public static final int SEARCH_SPELLING_LIMIT = 40;
    /** Matching words read from the database before ranking; above the largest one-letter group. */
    public static final int SEARCH_CANDIDATE_LIMIT = 50000;
    /** Search cache warm-up: prefixes of this length below a letter are cached too ... */
    public static final int SEARCH_WARM_PREFIX_LENGTH = 2;
    /** ... when they match at least this many words. */
    public static final int SEARCH_WARM_MIN_GROUP_SIZE = 200;
    public static final long SEARCH_WARM_PAUSE_MS = 50;

    /** Upper limits of the in-memory caches (least recently used entries go first). A full word is a
     *  few KB and a search answer ~40 short entries, so both stay around 20 MB at most. */
    public static final int CACHE_MAX_WORDS = 5000;
    public static final int CACHE_MAX_SEARCHES = 3000;

    /** Words one user can have liked at the same time. */
    public static final int MAX_LIKES_PER_USER = 200;

    /** Idioms and proverbs: phrases a search or a word's list returns, and candidates read before ranking. */
    public static final int PHRASE_SEARCH_LIMIT = 40;
    public static final int PHRASE_CANDIDATE_LIMIT = 400;
    public static final String PREFIX_PHRASE_ID = "PHR";

    public static final String PREFIX_WORD_ID = "WD";
    public static final String PREFIX_MEANING_ID = "MNG";
    public static final String PREFIX_REQUEST_ID = "REQ";

    //REST REQUEST FIELD NAMES
    public static final String KEY_SPELLING = "spelling";
    public static final String KEY_SEARCH_STRING = "searchString";
    public static final String KEY_ANTONYM = "antonym";
    public static final String KEY_SYNONYM = "synonym";
    public static final String KEY_WORD_COUNT = "wordCount";

    //Mongodb specific
    public static final String MONGO_DOC_KEY_ID = "id";
    public static final String MONGO_DOC_KEY_STATUS = "status";

    //Messages
    public static final String MESSAGES_DELETED_ENTITY = "Entity has been deleted.";
    public static final String MESSAGES_ID_NULLOREMPTY      = "Id is null/empty/mismatch:";
    public static final String MESSAGES_SPELLING_NULLOREMPTY = "spelling is null/empty.";
    public static final String MESSAGES_MEANING_NULLOREMPTY = "Meaning string is null/empty.";
    public static final String MESSAGES_SPELLING_EXISTS = "spelling exists:%s";
    public static final String MESSAGES_MEANING_PROVIDED = "Mutating meaning not allowed with this route";
    public static final String MESSAGES_REQUEST_MERGED = "Request Merged";

    public static class Messages {
        public static String UserProvidedIdForbidden(final String id) {
            return String.format("User provided id is not permissible for create:%s", id);
        }

        public static String SpellingExists(final String spelling) {
            return String.format("Word with the spelling: %s already exist", spelling);
        }

        public static String ForeignScriptSpelling(final String spelling) {
            return String.format("Spelling '%s' contains foreign-script characters (e.g. Devanagari, Arabic). Only Bengali characters and common punctuation are allowed.", spelling);
        }

        public static String EntityNotFound(final String entityId) {
            return String.format("Entity not found for id:%s", entityId);
        }
    }

    // ---------------------------------------------------------------
    // Word test (timed game): the test bank and the attempts
    // ---------------------------------------------------------------
    public static final String PREFIX_WORD_TEST_ID = "WT";
    public static final String PREFIX_TEST_ATTEMPT_ID = "WTA";
    public static final int TEST_QUESTION_COUNT = 40;
    public static final int TEST_OPTION_COUNT = 4;
    public static final int TEST_DURATION_SECONDS = 120;
    /** An answer that arrives this long after the end is still accepted (network delay). */
    public static final long TEST_ANSWER_GRACE_MS = 2000;
    /** Stored tests kept ready; topped up at startup. Also the most one generate call may create. */
    public static final int TEST_BANK_TARGET = 50;
    /** Random words read to build one test. */
    public static final int TEST_WORD_POOL_SIZE = 400;
    public static final int TEST_MEANING_MIN_LENGTH = 8;
    public static final int TEST_MEANING_MAX_LENGTH = 90;
    /** A visitor's attempt is removed by Mongo this long after it started. */
    public static final long TEST_VISITOR_ATTEMPT_TTL_HOURS = 24;
    /** Previous attempts returned to a signed-in user, newest first. */
    public static final int TEST_ATTEMPT_HISTORY_LIMIT = 50;
}
