package unit;

import org.junit.Test;
import word.objects.Word;
import word.search.SearchRanker;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;

public class SearchRankerTest {

    private static List<Word> words(final String... spellings) {
        return Arrays.stream(spellings)
            .map(spelling -> Word.builder().id("WD-" + spelling).spelling(spelling).build())
            .collect(Collectors.toList());
    }

    private static List<String> ranked(final String query, final int limit, final String... spellings) {
        return SearchRanker.rank(query, words(spellings), limit).stream()
            .map(Word::getSpelling)
            .collect(Collectors.toList());
    }

    @Test
    public void theExactMatchComesFirst_evenWhenOthersSortBeforeIt() {
        assertEquals(Arrays.asList("করা", "কর", "করী"), ranked("করা", 10, "কর", "করী", "করা"));
    }

    @Test
    public void singleWordsComeBeforePhrasesAndHyphenatedForms() {
        // করুণাময় is the longest of the three, and still comes first
        assertEquals(
            Arrays.asList("করুণাময়", "কর-কচি", "কর গোনা"),
            ranked("কর", 10, "কর গোনা", "কর-কচি", "করুণাময়"));
    }

    @Test
    public void shorterWordsComeBeforeLongerOnes() {
        assertEquals(Arrays.asList("করা", "করাত", "করানো"), ranked("কর", 10, "করানো", "করাত", "করা"));
    }

    @Test
    public void wordsOfTheSameLengthKeepDictionaryOrder() {
        assertEquals(Arrays.asList("করা", "করি", "করী"), ranked("কর", 10, "করী", "করা", "করি"));
    }

    @Test
    public void theLimitIsAppliedAfterRanking_soAGoodMatchLateInTheAlphabetSurvives() {
        // dictionary order would cut off after the two phrases
        assertEquals(Arrays.asList("কর", "করা"), ranked("কর", 2, "কর", "কর আদায়", "কর গোনা", "করা"));
    }

    @Test
    public void amongPhrasesTheShorterOneComesFirst() {
        assertEquals(Arrays.asList("কর গোনা", "কর আদায়কারী"), ranked("কর ", 10, "কর আদায়কারী", "কর গোনা"));
    }

    @Test
    public void lengthIsCountedInCharacters_notInJavaChars() {
        // U+1F600 is one character but two Java chars; it must not rank after the three-letter word
        final String withEmoji = "ক😀";
        assertEquals(Arrays.asList(withEmoji, "কলম"), ranked("ক", 10, "কলম", withEmoji));
    }

    @Test
    public void wordsWithoutASpellingAreLeftOut() {
        final List<Word> candidates = new ArrayList<>(words("করা"));
        candidates.add(null);
        candidates.add(Word.builder().id("WD-none").build());
        assertEquals(1, SearchRanker.rank("কর", candidates, 10).size());
    }

    @Test
    public void theInputListIsNotChanged_andTheIdsAreKept() {
        final List<Word> candidates = words("করী", "কর");
        final List<Word> result = SearchRanker.rank("কর", candidates, 10);

        assertEquals("করী", candidates.get(0).getSpelling());
        assertEquals("WD-কর", result.get(0).getId());
    }

    @Test
    public void aLimitOfZeroOrLessGivesNothing() {
        assertEquals(0, ranked("কর", 0, "কর").size());
        assertEquals(0, ranked("কর", -1, "কর").size());
    }
}
