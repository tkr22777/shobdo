package unit;

import org.junit.Test;
import word.objects.Word;
import word.search.PrefixGroups;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PrefixGroupsTest {

    private static List<Word> words(final String... spellings) {
        return Arrays.stream(spellings)
            .map(spelling -> Word.builder().spelling(spelling).build())
            .collect(Collectors.toList());
    }

    private static List<String> spellings(final List<Word> words) {
        return words.stream().map(Word::getSpelling).collect(Collectors.toList());
    }

    @Test
    public void banglaLetters_areTheVowelsAndConsonantsInAlphabetOrder() {
        final List<String> letters = PrefixGroups.banglaLetters();

        assertEquals("অ", letters.get(0));
        assertEquals("ৎ", letters.get(letters.size() - 1));
        assertTrue(letters.containsAll(Arrays.asList("আ", "ঔ", "ক", "ব", "হ")));
        assertEquals(45, letters.size()); // 12 vowels (with ঌ) + 32 consonants + ৎ
    }

    @Test
    public void banglaLetters_leaveOutSignsDigitsAndUnassignedCodePoints() {
        final List<String> letters = PrefixGroups.banglaLetters();

        assertFalse(letters.contains("া"));       // vowel sign
        assertFalse(letters.contains("্"));       // hasanta
        assertFalse(letters.contains("১"));       // digit
        assertFalse(letters.contains("঑"));  // unassigned gap between ঐ and ও
    }

    @Test
    public void byPrefix_groupsWordsByTheirFirstCharacters() {
        final Map<String, List<Word>> groups =
            PrefixGroups.byPrefix(words("কলম", "কলা", "কাক", "কল"), 2, 1);

        assertEquals(Arrays.asList("কল", "কা"), new ArrayList<>(groups.keySet()));
        assertEquals(Arrays.asList("কলম", "কলা", "কল"), spellings(groups.get("কল")));
        assertEquals(Collections.singletonList("কাক"), spellings(groups.get("কা")));
    }

    @Test
    public void byPrefix_dropsGroupsSmallerThanTheMinimum() {
        final Map<String, List<Word>> groups = PrefixGroups.byPrefix(words("কলম", "কলা", "কাক"), 2, 2);

        assertEquals(Collections.singleton("কল"), groups.keySet());
    }

    @Test
    public void byPrefix_ignoresWordsShorterThanThePrefix_andWordsWithoutASpelling() {
        final List<Word> candidates = new ArrayList<>(words("ক", "কল"));
        candidates.add(null);
        candidates.add(Word.builder().build());

        final Map<String, List<Word>> groups = PrefixGroups.byPrefix(candidates, 2, 1);

        assertEquals(Collections.singleton("কল"), groups.keySet());
        assertEquals(1, groups.get("কল").size());
    }
}
