package unit;

import word.objects.Meaning;
import word.objects.Word;
import wordtest.TestBuilder;
import wordtest.objects.StoredTest;
import wordtest.objects.TestOption;
import wordtest.objects.TestQuestion;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** Words and tests for the word test unit and integration tests. */
public final class WordTestFixtures {

    private static final String[] SPELLING_LETTERS = {"ক", "খ", "গ", "ঘ", "ঙ", "চ", "ছ", "ট", "ঠ", "ড"};
    private static final String[] DIGITS = {"০", "১", "২", "৩", "৪", "৫", "৬", "৭", "৮", "৯"};

    private WordTestFixtures() {}

    /** A three-letter Bengali spelling, different for every n below 1000. */
    public static String spelling(final int n) {
        return SPELLING_LETTERS[(n / 100) % 10] + SPELLING_LETTERS[(n / 10) % 10] + SPELLING_LETTERS[n % 10];
    }

    /** A usable meaning, different for every n, sharing no letter with any spelling above. */
    public static String meaningText(final int n) {
        return "সহজ অর্থ নম্বর " + DIGITS[(n / 100) % 10] + DIGITS[(n / 10) % 10] + DIGITS[n % 10];
    }

    public static Word word(final String id, final String spelling, final Meaning... meanings) {
        final HashMap<String, Meaning> byId = new HashMap<>();
        for (final Meaning meaning : meanings) {
            byId.put(meaning.getId(), meaning);
        }
        return Word.builder().id(id).spelling(spelling).meanings(byId).build();
    }

    public static Meaning meaning(final String id, final String text, final String partOfSpeech) {
        return Meaning.builder().id(id).text(text).partOfSpeech(partOfSpeech).build();
    }

    /** The n-th usable word: one spelling, one meaning. */
    public static Word usableWord(final int n, final String partOfSpeech) {
        return word("WD-fixture-" + n, spelling(n), meaning("MNG-fixture-" + n, meaningText(n), partOfSpeech));
    }

    public static List<Word> usableWords(final int count) {
        final List<Word> words = new ArrayList<>();
        for (int n = 0; n < count; n++) {
            words.add(usableWord(n, "বিশেষ্য"));
        }
        return words;
    }

    /** The letter of the right option of question number n (1-based) in {@link #questions(int)}. */
    public static String correctOptionId(final int questionNumber) {
        return TestBuilder.optionId(questionNumber % 4);
    }

    public static String wrongOptionId(final int questionNumber) {
        return TestBuilder.optionId((questionNumber + 1) % 4);
    }

    /** `count` valid questions, without ids: question n asks spelling(n) and its right option is correctOptionId(n). */
    public static List<TestQuestion> questions(final int count) {
        final List<TestQuestion> questions = new ArrayList<>();
        for (int n = 1; n <= count; n++) {
            final List<TestOption> options = new ArrayList<>();
            for (int o = 0; o < 4; o++) {
                options.add(new TestOption(TestBuilder.optionId(o), meaningText(n * 4 + o)));
            }
            questions.add(TestQuestion.builder()
                .wordId("WD-fixture-" + n)
                .spelling(spelling(n))
                .options(options)
                .correctOptionId(correctOptionId(n))
                .build());
        }
        return questions;
    }

    /** A stored test whose questions have the ids Q1, Q2, ... */
    public static StoredTest storedTest(final String id, final int questionCount) {
        final List<TestQuestion> questions = questions(questionCount);
        for (int i = 0; i < questions.size(); i++) {
            questions.get(i).setId("Q" + (i + 1));
        }
        return StoredTest.builder().id(id).createdAt(1000L).questions(questions).build();
    }
}
