package word.search;

import word.objects.Word;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Orders the words that match a search so the one the user most likely wants comes first.
 * Pure logic: no database, no cache.
 */
public final class SearchRanker {

    private SearchRanker() {}

    /** The {@code limit} best matches for {@code query}, best first. The input is not modified. */
    public static List<Word> rank(final String query, final Collection<Word> candidates, final int limit) {
        final Comparator<String> bestFirst = bestFirst(query);
        return candidates.stream()
            .filter(word -> word != null && word.getSpelling() != null)
            .sorted((a, b) -> bestFirst.compare(a.getSpelling(), b.getSpelling()))
            .limit(Math.max(limit, 0))
            .collect(Collectors.toList());
    }

    /**
     * Best first: the exact match, then single words before phrases, then shorter spellings
     * (closer to what was typed), then dictionary order.
     */
    static Comparator<String> bestFirst(final String query) {
        return Comparator
            .comparing((String spelling) -> !spelling.equals(query))
            .thenComparing(SearchRanker::isPhrase)
            .thenComparingInt(SearchRanker::length)
            .thenComparing(Comparator.naturalOrder());
    }

    /** More than one word: the spelling has a space or a hyphen in it. */
    static boolean isPhrase(final String spelling) {
        return spelling.codePoints().anyMatch(c -> c == '-' || Character.isWhitespace(c));
    }

    /** Length in characters as Unicode counts them, not in Java chars. */
    static int length(final String spelling) {
        return spelling.codePointCount(0, spelling.length());
    }
}
