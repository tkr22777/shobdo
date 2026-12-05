package word.search;

import word.objects.Word;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Picks the prefixes worth computing ahead of time: every Bengali letter, and the longer
 * prefixes below a letter that still match many words. Pure logic: no database, no cache.
 */
public final class PrefixGroups {

    private static final int FIRST_LETTER = 0x0985; // অ
    private static final int LAST_LETTER = 0x09B9;  // হ
    private static final int KHANDA_TA = 0x09CE;    // ৎ

    private PrefixGroups() {}

    /** Every letter a Bengali word can start with, in alphabet order. */
    public static List<String> banglaLetters() {
        final List<String> letters = new ArrayList<>();
        for (int codePoint = FIRST_LETTER; codePoint <= LAST_LETTER; codePoint++) {
            if (Character.isLetter(codePoint)) { // skips the unassigned gaps in the block
                letters.add(new String(Character.toChars(codePoint)));
            }
        }
        letters.add(new String(Character.toChars(KHANDA_TA)));
        return letters;
    }

    /**
     * Groups words by their first {@code length} characters and keeps the groups with at least
     * {@code minGroupSize} words. Words shorter than {@code length} belong to no group.
     */
    public static Map<String, List<Word>> byPrefix(final Collection<Word> words,
                                                   final int length,
                                                   final int minGroupSize) {
        final Map<String, List<Word>> groups = new LinkedHashMap<>();
        for (final Word word : words) {
            final String prefix = word == null ? null : prefix(word.getSpelling(), length);
            if (prefix != null) {
                groups.computeIfAbsent(prefix, key -> new ArrayList<>()).add(word);
            }
        }
        groups.values().removeIf(group -> group.size() < minGroupSize);
        return groups;
    }

    /** The first {@code length} characters of the text, or null when it is shorter than that. */
    static String prefix(final String text, final int length) {
        if (text == null || length <= 0 || text.codePointCount(0, text.length()) < length) {
            return null;
        }
        return text.substring(0, text.offsetByCodePoints(0, length));
    }

    /** Every prefix of the text, shortest first, ending with the text itself. */
    static List<String> allPrefixes(final String text) {
        final List<String> prefixes = new ArrayList<>();
        if (text == null) {
            return prefixes;
        }
        for (int end = 0; end < text.length(); ) {
            end = text.offsetByCodePoints(end, 1);
            prefixes.add(text.substring(0, end));
        }
        return prefixes;
    }
}
