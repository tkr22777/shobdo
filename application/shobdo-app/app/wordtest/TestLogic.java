package wordtest;

import exceptions.EntityDoesNotExist;
import exceptions.NoTestAvailable;
import utilities.Constants;
import utilities.ShobdoLogger;
import word.objects.Word;
import word.stores.WordStore;
import wordtest.objects.StoredTest;
import wordtest.objects.TestOption;
import wordtest.objects.TestQuestion;
import wordtest.objects.TestSummary;
import wordtest.stores.TestStore;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** The test bank: stored tests with their answers. */
public class TestLogic {

    private static final ShobdoLogger log = new ShobdoLogger(TestLogic.class);
    private static final int LIST_LIMIT = 200;

    private final TestStore testStore;
    private final WordStore wordStore;
    private final Clock clock;
    private final Random random;

    public TestLogic(final TestStore testStore, final WordStore wordStore, final Clock clock, final Random random) {
        this.testStore = testStore;
        this.wordStore = wordStore;
        this.clock = clock;
        this.random = random;
    }

    public StoredTest createTest(final List<TestQuestion> questions) {
        final StoredTest test = StoredTest.builder()
            .id(String.format("%s-%s", Constants.PREFIX_WORD_TEST_ID, UUID.randomUUID()))
            .createdAt(clock.millis())
            .questions(validated(questions))
            .build();
        return testStore.create(test);
    }

    public StoredTest getTest(final String testId) {
        final StoredTest test = testStore.getById(testId);
        if (test == null) {
            throw new EntityDoesNotExist(Constants.Messages.EntityNotFound(testId));
        }
        return test;
    }

    /** The test of an attempt: still readable after the test was deleted from the bank. */
    public StoredTest getTestOfAttempt(final String testId) {
        final StoredTest test = testStore.getByIdAnyStatus(testId);
        if (test == null) {
            throw new EntityDoesNotExist(Constants.Messages.EntityNotFound(testId));
        }
        return test;
    }

    /** Replaces the questions of a test; its id and creation time stay. */
    public StoredTest updateTest(final String testId, final List<TestQuestion> questions) {
        final StoredTest test = getTest(testId);
        test.setQuestions(validated(questions));
        return testStore.update(test);
    }

    public void deleteTest(final String testId) {
        getTest(testId);
        testStore.delete(testId);
    }

    public List<TestSummary> listTests() {
        return testStore.list(LIST_LIMIT);
    }

    /** A random test for a new attempt. */
    public StoredTest getRandomTest() {
        final StoredTest test = testStore.getRandom();
        if (test == null) {
            throw new NoTestAvailable("No test is ready yet");
        }
        return test;
    }

    /**
     * Builds and stores up to `count` tests from random words. Returns the ones stored: fewer than
     * asked when the dictionary cannot supply enough usable words.
     */
    public List<TestSummary> generate(final int count) {
        if (count < 1 || count > Constants.TEST_BANK_TARGET) {
            throw new IllegalArgumentException("count must be between 1 and " + Constants.TEST_BANK_TARGET);
        }
        return buildAndStore(count);
    }

    private List<TestSummary> buildAndStore(final int count) {
        final List<TestSummary> created = new ArrayList<>();
        while (created.size() < count && !Thread.currentThread().isInterrupted()) {
            final List<Word> pool = wordStore.getRandomWords(Constants.TEST_WORD_POOL_SIZE);
            final List<TestQuestion> questions = TestBuilder.build(pool, Constants.TEST_QUESTION_COUNT, random);
            if (questions.isEmpty()) {
                log.info("@TL001 not enough usable words for a test in a pool of " + pool.size());
                break;
            }
            final StoredTest test = createTest(questions);
            created.add(new TestSummary(test.getId(), test.getCreatedAt(), test.getQuestions().size()));
        }
        return created;
    }

    /** Tops the bank up to `target` ACTIVE tests. Returns how many were added. */
    public int ensureBank(final int target) {
        final long missing = target - testStore.countActive();
        if (missing <= 0) {
            return 0;
        }
        final int added = buildAndStore((int) missing).size();
        log.info("@TL002 test bank topped up: " + added + " of " + missing + " missing tests added");
        return added;
    }

    /**
     * Checks the questions of a test and returns them with ids Q1, Q2, ... by position. A test has
     * a fixed number of questions; a question has a word, options A–D in order with different
     * texts, and names one of them as correct.
     */
    static List<TestQuestion> validated(final List<TestQuestion> questions) {
        if (questions == null || questions.size() != Constants.TEST_QUESTION_COUNT) {
            throw new IllegalArgumentException("A test needs exactly " + Constants.TEST_QUESTION_COUNT + " questions");
        }
        final List<TestQuestion> result = new ArrayList<>();
        for (int i = 0; i < questions.size(); i++) {
            final String questionId = "Q" + (i + 1);
            final TestQuestion question = questions.get(i);
            if (question == null || isBlank(question.getSpelling())) {
                throw new IllegalArgumentException(questionId + ": spelling is required");
            }
            final List<TestOption> options = question.getOptions();
            if (options == null || options.size() != Constants.TEST_OPTION_COUNT) {
                throw new IllegalArgumentException(questionId + ": needs exactly " + Constants.TEST_OPTION_COUNT + " options");
            }
            final List<TestOption> cleanOptions = new ArrayList<>();
            final Set<String> ids = new HashSet<>();
            final Set<String> texts = new HashSet<>();
            for (int j = 0; j < options.size(); j++) {
                final TestOption option = options.get(j);
                if (option == null || isBlank(option.getText())) {
                    throw new IllegalArgumentException(questionId + ": every option needs a text");
                }
                if (!TestBuilder.optionId(j).equals(option.getId())) {
                    throw new IllegalArgumentException(questionId + ": option ids must be A, B, C, D in that order");
                }
                if (!texts.add(option.getText().trim())) {
                    throw new IllegalArgumentException(questionId + ": options must be different");
                }
                ids.add(option.getId());
                cleanOptions.add(new TestOption(option.getId(), option.getText().trim()));
            }
            if (!ids.contains(question.getCorrectOptionId())) {
                throw new IllegalArgumentException(questionId + ": correctOptionId must be one of the options");
            }
            result.add(TestQuestion.builder()
                .id(questionId)
                .wordId(question.getWordId())
                .spelling(question.getSpelling().trim())
                .options(cleanOptions)
                .correctOptionId(question.getCorrectOptionId())
                .build());
        }
        return result;
    }

    private static boolean isBlank(final String text) {
        return text == null || text.trim().isEmpty();
    }
}
