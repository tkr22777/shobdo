package unit;

import org.junit.Test;
import word.objects.Word;
import wordtest.TestBuilder;
import wordtest.objects.TestOption;
import wordtest.objects.TestQuestion;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static unit.WordTestFixtures.meaning;
import static unit.WordTestFixtures.meaningText;
import static unit.WordTestFixtures.spelling;
import static unit.WordTestFixtures.usableWord;
import static unit.WordTestFixtures.usableWords;
import static unit.WordTestFixtures.word;

public class TestBuilderTest {

    private static final String NOUN = "বিশেষ্য";
    private static final String VERB = "ক্রিয়া";

    private static String repeat(final String text, final int times) {
        final StringBuilder builder = new StringBuilder();
        for (int i = 0; i < times; i++) {
            builder.append(text);
        }
        return builder.toString();
    }

    private static Set<String> optionTexts(final TestQuestion question) {
        return question.getOptions().stream().map(TestOption::getText).collect(Collectors.toSet());
    }

    private static String correctText(final TestQuestion question) {
        return question.getOptions().stream()
            .filter(option -> option.getId().equals(question.getCorrectOptionId()))
            .findFirst().get().getText();
    }

    private static TestQuestion questionFor(final List<TestQuestion> questions, final String spelling) {
        return questions.stream().filter(q -> q.getSpelling().equals(spelling)).findFirst().orElse(null);
    }

    /* The word */

    @Test
    public void isEligibleSpelling_oneBengaliWord_true() {
        assertTrue(TestBuilder.isEligibleSpelling("কলম"));
        assertTrue(TestBuilder.isEligibleSpelling("বৃষ্টি"));
    }

    @Test
    public void isEligibleSpelling_withSpace_false() {
        assertFalse(TestBuilder.isEligibleSpelling("কাজ করা"));
    }

    @Test
    public void isEligibleSpelling_withHyphen_false() {
        assertFalse(TestBuilder.isEligibleSpelling("আসা-যাওয়া"));
    }

    @Test
    public void isEligibleSpelling_otherScript_false() {
        assertFalse(TestBuilder.isEligibleSpelling("pen"));
        assertFalse(TestBuilder.isEligibleSpelling("কলমa"));
        assertFalse(TestBuilder.isEligibleSpelling("कलम"));
    }

    @Test
    public void isEligibleSpelling_emptyOrNull_false() {
        assertFalse(TestBuilder.isEligibleSpelling(""));
        assertFalse(TestBuilder.isEligibleSpelling(null));
    }

    /* The meaning */

    @Test
    public void isEligibleMeaning_lengthLimits_8To90Characters() {
        assertFalse(TestBuilder.isEligibleMeaning(repeat("ম", 7), "কলম"));
        assertTrue(TestBuilder.isEligibleMeaning(repeat("ম", 8), "কলম"));
        assertTrue(TestBuilder.isEligibleMeaning(repeat("ম", 90), "কলম"));
        assertFalse(TestBuilder.isEligibleMeaning(repeat("ম", 91), "কলম"));
    }

    @Test
    public void isEligibleMeaning_surroundingSpaces_doNotCount() {
        assertFalse(TestBuilder.isEligibleMeaning("  " + repeat("ম", 7) + "  ", "কলম"));
        assertTrue(TestBuilder.isEligibleMeaning("  " + repeat("ম", 90) + "  ", "কলম"));
    }

    @Test
    public void isEligibleMeaning_containsTheWord_false() {
        assertFalse(TestBuilder.isEligibleMeaning("লেখার জন্য কলম ব্যবহার হয়", "কলম"));
        assertTrue(TestBuilder.isEligibleMeaning("লেখার জন্য যা ব্যবহার হয়", "কলম"));
    }

    @Test
    public void isEligibleMeaning_withLettersOfAnotherScript_false() {
        assertFalse(TestBuilder.isEligibleMeaning("লেখার যন্ত্র (pen)", "কলম"));
        assertFalse(TestBuilder.isEligibleMeaning("a writing tool", "কলম"));
        assertFalse(TestBuilder.isEligibleMeaning("লেখার যন্ত্র कलम", "কলম"));
    }

    @Test
    public void isEligibleMeaning_bengaliWithDigitsAndPunctuation_true() {
        assertTrue(TestBuilder.isEligibleMeaning("লেখার যন্ত্র, কালি দিয়ে (১২টি) 3।", "কলম"));
    }

    @Test
    public void isEligibleMeaning_noBengaliLetterAtAll_false() {
        assertFalse(TestBuilder.isEligibleMeaning("1234 5678 - 90", "কলম"));
    }

    @Test
    public void isEligibleMeaning_null_false() {
        assertFalse(TestBuilder.isEligibleMeaning(null, "কলম"));
    }

    /* A whole test */

    @Test
    public void build_enoughWords_givesTheAskedNumberOfQuestionsOnDifferentWords() {
        final List<TestQuestion> questions = TestBuilder.build(usableWords(60), 40, new Random(1));

        assertEquals(40, questions.size());
        assertEquals(40, questions.stream().map(TestQuestion::getSpelling).distinct().count());
    }

    @Test
    public void build_everyQuestion_hasFourDifferentOptionsNamedAToD() {
        final List<TestQuestion> questions = TestBuilder.build(usableWords(60), 40, new Random(2));

        for (final TestQuestion question : questions) {
            assertEquals(Arrays.asList("A", "B", "C", "D"),
                question.getOptions().stream().map(TestOption::getId).collect(Collectors.toList()));
            assertEquals(4, optionTexts(question).size());
        }
    }

    @Test
    public void build_everyQuestion_marksTheMeaningOfItsWordAsCorrect() {
        final List<Word> pool = usableWords(60);

        final List<TestQuestion> questions = TestBuilder.build(pool, 40, new Random(3));

        for (final TestQuestion question : questions) {
            final Word asked = pool.stream()
                .filter(w -> w.getSpelling().equals(question.getSpelling())).findFirst().get();
            assertEquals(asked.getId(), question.getWordId());
            assertEquals(asked.getMeanings().values().iterator().next().getText(), correctText(question));
        }
    }

    @Test
    public void build_correctOption_isNotAlwaysInTheSamePlace() {
        final List<TestQuestion> questions = TestBuilder.build(usableWords(60), 40, new Random(4));

        final Set<String> correctIds = questions.stream()
            .map(TestQuestion::getCorrectOptionId).collect(Collectors.toSet());
        assertEquals(new HashSet<>(Arrays.asList("A", "B", "C", "D")), correctIds);
    }

    @Test
    public void build_sameWordsAndSameRandom_giveTheSameTest() {
        assertEquals(
            TestBuilder.build(usableWords(60), 40, new Random(5)),
            TestBuilder.build(usableWords(60), 40, new Random(5)));
    }

    @Test
    public void build_poolTooSmall_givesNoQuestions() {
        assertTrue(TestBuilder.build(usableWords(39), 40, new Random(6)).isEmpty());
        assertTrue(TestBuilder.build(new ArrayList<>(), 40, new Random(6)).isEmpty());
    }

    @Test
    public void build_wordsThatCannotBeAsked_areNeitherAskedNorOfferedAsOptions() {
        final List<Word> pool = usableWords(8);
        pool.add(word("WD-space", "কাজ করা", meaning("M1", "কোনো কিছু সম্পন্ন করা বা ঘটানো", VERB)));
        pool.add(word("WD-hyphen", "আসা-যাওয়া", meaning("M2", "বারবার যাতায়াত করার অভ্যাস", NOUN)));
        pool.add(word("WD-short", "চটক", meaning("M3", "ছোট", NOUN)));
        pool.add(word("WD-english", "ছটক", meaning("M4", "a writing tool for paper", NOUN)));
        pool.add(word("WD-gives-away", "ঠডক", meaning("M5", "ঠডক নামের একটি জিনিস", NOUN)));
        pool.add(word("WD-no-meanings", "টঠড"));
        pool.add(Word.builder().id("WD-null-meanings").spelling("ডঠট").build());

        for (int seed = 0; seed < 20; seed++) {
            final List<TestQuestion> questions = TestBuilder.build(pool, 8, new Random(seed));

            assertEquals(8, questions.size());
            for (final TestQuestion question : questions) {
                assertTrue(question.getWordId().startsWith("WD-fixture-"));
                for (final String text : optionTexts(question)) {
                    assertTrue(text, text.startsWith("সহজ অর্থ নম্বর"));
                }
            }
        }
    }

    @Test
    public void build_wordWithSeveralMeanings_asksTheFirstUsableOneByMeaningId() {
        final List<Word> pool = usableWords(5);
        pool.add(word("WD-many", "ঙঙঙ",
            meaning("M-1", "ছোট", NOUN),
            meaning("M-2", "প্রথম ব্যবহারযোগ্য অর্থ", NOUN),
            meaning("M-3", "দ্বিতীয় ব্যবহারযোগ্য অর্থ", NOUN)));

        final List<TestQuestion> questions = TestBuilder.build(pool, 6, new Random(7));

        assertEquals("প্রথম ব্যবহারযোগ্য অর্থ", correctText(questionFor(questions, "ঙঙঙ")));
    }

    @Test
    public void build_wrongOptions_areNeverAnotherMeaningOfTheAskedWord() {
        // "ঙঙঙ" has a second meaning that is also the meaning of another word: it must not be offered
        final String shared = "দুই শব্দের একই অর্থ";
        final List<Word> pool = new ArrayList<>();
        pool.add(word("WD-asked", "ঙঙঙ",
            meaning("M-1", "প্রশ্নের সঠিক উত্তর", NOUN),
            meaning("M-2", shared, NOUN)));
        pool.add(word("WD-twin", "ঙঙক", meaning("M-3", shared, NOUN)));
        pool.add(usableWord(1, NOUN));
        pool.add(usableWord(2, NOUN));
        pool.add(usableWord(3, NOUN));

        for (int seed = 0; seed < 20; seed++) {
            final TestQuestion question = questionFor(TestBuilder.build(pool, 5, new Random(seed)), "ঙঙঙ");

            assertEquals(new HashSet<>(Arrays.asList(
                "প্রশ্নের সঠিক উত্তর", meaningText(1), meaningText(2), meaningText(3))), optionTexts(question));
        }
    }

    @Test
    public void build_twoOtherWordsWithTheSameMeaning_offerItOnlyOnce() {
        // seen from "ঙঙঙ" there are three other words but only two different meanings: not enough
        final String shared = "দুই শব্দের একই অর্থ";
        final List<Word> pool = Arrays.asList(
            word("WD-asked", "ঙঙঙ", meaning("M-1", "প্রশ্নের সঠিক উত্তর", NOUN)),
            word("WD-twin-1", "ঙঙক", meaning("M-2", shared, NOUN)),
            word("WD-twin-2", "ঙঙখ", meaning("M-3", shared, NOUN)),
            usableWord(1, NOUN));

        for (int seed = 0; seed < 20; seed++) {
            assertTrue(TestBuilder.build(pool, 1, new Random(seed)).isEmpty());
        }
    }

    @Test
    public void build_sameSpellingTwiceInThePool_isAskedOnce() {
        final List<Word> pool = usableWords(6);
        pool.add(word("WD-copy", spelling(0), meaning("M-copy", "একই বানানের আরেকটি ভুক্তি", NOUN)));

        for (int seed = 0; seed < 20; seed++) {
            final List<TestQuestion> questions = TestBuilder.build(pool, 6, new Random(seed));

            assertEquals(6, questions.size());
            assertEquals(6, questions.stream().map(TestQuestion::getSpelling).distinct().count());
        }
        assertTrue(TestBuilder.build(pool, 7, new Random(1)).isEmpty());
    }

    @Test
    public void build_enoughWordsOfTheSamePartOfSpeech_wrongOptionsAllComeFromThem() {
        final List<Word> pool = new ArrayList<>();
        for (int n = 0; n < 4; n++) {
            pool.add(usableWord(n, NOUN));
        }
        for (int n = 4; n < 30; n++) {
            pool.add(usableWord(n, VERB));
        }

        for (int seed = 0; seed < 20; seed++) {
            final TestQuestion question = questionFor(TestBuilder.build(pool, 30, new Random(seed)), spelling(0));

            assertEquals(new HashSet<>(Arrays.asList(
                meaningText(0), meaningText(1), meaningText(2), meaningText(3))), optionTexts(question));
        }
    }

    @Test
    public void build_tooFewWordsOfTheSamePartOfSpeech_fillsUpWithOthers() {
        final List<Word> pool = new ArrayList<>();
        pool.add(usableWord(0, NOUN));
        pool.add(usableWord(1, NOUN));
        for (int n = 2; n < 12; n++) {
            pool.add(usableWord(n, VERB));
        }

        for (int seed = 0; seed < 20; seed++) {
            final TestQuestion question = questionFor(TestBuilder.build(pool, 12, new Random(seed)), spelling(0));

            assertEquals(4, optionTexts(question).size());
            assertTrue(optionTexts(question).contains(meaningText(1)));
        }
    }

    @Test
    public void build_wordWithoutPartOfSpeech_stillGetsThreeWrongOptions() {
        final List<Word> pool = new ArrayList<>();
        for (int n = 0; n < 6; n++) {
            pool.add(usableWord(n, null));
        }

        final List<TestQuestion> questions = TestBuilder.build(pool, 6, new Random(8));

        assertEquals(6, questions.size());
        questions.forEach(question -> assertEquals(4, optionTexts(question).size()));
    }
}
