package wordtest;

import utilities.BanglaUtil;
import utilities.Constants;
import word.objects.Meaning;
import word.objects.Word;
import wordtest.objects.TestOption;
import wordtest.objects.TestQuestion;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * The rules for turning words into questions. Pure: no database, no clock; the only outside
 * input is the Random that shuffles.
 */
public final class TestBuilder {

    /** Bengali characters (and the joiners used inside conjuncts) only: so no space, hyphen or other script. */
    private static final Pattern SINGLE_BENGALI_WORD = Pattern.compile("[\\u0980-\\u09FF\\u200C\\u200D]+");

    private static final int WRONG_OPTION_COUNT = Constants.TEST_OPTION_COUNT - 1;

    private TestBuilder() {}

    /** The letter of the option at a position: A for 0, B for 1, ... */
    public static String optionId(final int index) {
        return String.valueOf((char) ('A' + index));
    }

    /** A word can be asked only if it is one Bengali word. */
    public static boolean isEligibleSpelling(final String spelling) {
        return spelling != null && SINGLE_BENGALI_WORD.matcher(spelling).matches();
    }

    /** A meaning can be shown only if it is short, Bengali, and does not give the word away. */
    public static boolean isEligibleMeaning(final String text, final String spelling) {
        if (text == null) {
            return false;
        }
        final String meaning = clean(text);
        return meaning.length() >= Constants.TEST_MEANING_MIN_LENGTH
            && meaning.length() <= Constants.TEST_MEANING_MAX_LENGTH
            && !meaning.contains(spelling)
            && isBengaliText(meaning);
    }

    /** At least one Bengali letter, and no letter of another script. Digits and punctuation are fine. */
    static boolean isBengaliText(final String text) {
        boolean hasBengaliLetter = false;
        for (int i = 0; i < text.length(); ) {
            final int codePoint = text.codePointAt(i);
            if (Character.isLetter(codePoint)) {
                if (Character.UnicodeBlock.of(codePoint) != Character.UnicodeBlock.BENGALI) {
                    return false;
                }
                hasBengaliLetter = true;
            }
            i += Character.charCount(codePoint);
        }
        return hasBengaliLetter;
    }

    /**
     * Builds the questions of one test from a pool of words: each asks a different word and offers
     * its meaning among three meanings of other words. Returns exactly `questionCount` questions
     * (without ids), or an empty list when the pool cannot supply that many.
     */
    public static List<TestQuestion> build(final List<Word> pool, final int questionCount, final Random random) {
        final List<Candidate> candidates = candidates(pool);
        Collections.shuffle(candidates, random);
        final List<TestQuestion> questions = new ArrayList<>();
        for (final Candidate asked : candidates) {
            if (questions.size() == questionCount) {
                break;
            }
            final List<String> wrong = wrongOptions(asked, candidates, random);
            if (wrong.size() == WRONG_OPTION_COUNT) {
                questions.add(question(asked, wrong, random));
            }
        }
        return questions.size() == questionCount ? questions : new ArrayList<>();
    }

    /** The askable words of the pool, one per spelling, each with the meaning that will be its answer. */
    private static List<Candidate> candidates(final List<Word> pool) {
        final Map<String, Candidate> bySpelling = new LinkedHashMap<>();
        for (final Word word : pool) {
            final Candidate candidate = candidateOf(word);
            if (candidate != null) {
                bySpelling.putIfAbsent(candidate.spelling, candidate);
            }
        }
        return new ArrayList<>(bySpelling.values());
    }

    private static Candidate candidateOf(final Word word) {
        if (word == null || word.getMeanings() == null || !isEligibleSpelling(clean(word.getSpelling()))) {
            return null;
        }
        final String spelling = clean(word.getSpelling());
        final Set<String> ownTexts = new HashSet<>();
        Meaning answer = null;
        // sorted by meaning id, so the same word always gives the same answer
        for (final Meaning meaning : new TreeMap<>(word.getMeanings()).values()) {
            if (meaning == null || meaning.getText() == null) {
                continue;
            }
            ownTexts.add(clean(meaning.getText()));
            if (answer == null && isEligibleMeaning(meaning.getText(), spelling)) {
                answer = meaning;
            }
        }
        return answer == null
            ? null
            : new Candidate(word.getId(), spelling, clean(answer.getText()), clean(answer.getPartOfSpeech()), ownTexts);
    }

    /**
     * Three different meanings of other words, none of them a meaning of the asked word; meanings
     * with the asked word's part of speech come first. Fewer than three when the pool is too small.
     */
    private static List<String> wrongOptions(final Candidate asked, final List<Candidate> candidates, final Random random) {
        final List<Candidate> others = new ArrayList<>();
        for (final Candidate candidate : candidates) {
            if (!asked.ownTexts.contains(candidate.text)) {
                others.add(candidate);
            }
        }
        Collections.shuffle(others, random);
        // a stable sort: the shuffled order survives inside each group
        others.sort((a, b) -> Boolean.compare(!samePartOfSpeech(asked, a), !samePartOfSpeech(asked, b)));
        final Set<String> wrong = new LinkedHashSet<>();
        for (final Candidate other : others) {
            if (wrong.size() == WRONG_OPTION_COUNT) {
                break;
            }
            wrong.add(other.text);
        }
        return new ArrayList<>(wrong);
    }

    private static boolean samePartOfSpeech(final Candidate asked, final Candidate other) {
        return !asked.partOfSpeech.isEmpty() && asked.partOfSpeech.equals(other.partOfSpeech);
    }

    private static TestQuestion question(final Candidate asked, final List<String> wrong, final Random random) {
        final List<String> texts = new ArrayList<>(wrong);
        texts.add(asked.text);
        Collections.shuffle(texts, random);
        final List<TestOption> options = new ArrayList<>();
        for (int i = 0; i < texts.size(); i++) {
            options.add(new TestOption(optionId(i), texts.get(i)));
        }
        return TestQuestion.builder()
            .wordId(asked.wordId)
            .spelling(asked.spelling)
            .options(options)
            .correctOptionId(optionId(texts.indexOf(asked.text)))
            .build();
    }

    private static String clean(final String text) {
        return text == null ? "" : BanglaUtil.normalize(text).trim();
    }

    /** An askable word with the meaning chosen as its answer. */
    private static final class Candidate {
        private final String wordId;
        private final String spelling;
        private final String text;
        private final String partOfSpeech;
        /** Every meaning of the word: none of them may be offered as a wrong option. */
        private final Set<String> ownTexts;

        private Candidate(final String wordId, final String spelling, final String text,
                          final String partOfSpeech, final Set<String> ownTexts) {
            this.wordId = wordId;
            this.spelling = spelling;
            this.text = text;
            this.partOfSpeech = partOfSpeech;
            this.ownTexts = ownTexts;
        }
    }
}
