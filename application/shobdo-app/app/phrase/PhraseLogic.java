package phrase;

import exceptions.EntityDoesNotExist;
import exceptions.PhraseRefused;
import phrase.objects.Phrase;
import phrase.objects.PhraseKind;
import phrase.objects.PhraseMeaning;
import phrase.objects.PhraseSource;
import phrase.objects.PhraseSummary;
import phrase.stores.PhraseStore;
import utilities.BanglaUtil;
import utilities.Constants;
import utilities.ShobdoLogger;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Idioms and proverbs: checks, storage and search. */
public class PhraseLogic {

    private static final ShobdoLogger log = new ShobdoLogger(PhraseLogic.class);
    /* what separates the words of a phrase */
    private static final Pattern WORD_SEPARATORS = Pattern.compile("[\\s,;:!?।॥'\"‘’“”()\\[\\]{}/\\-–—…]+");
    private static final Pattern BENGALI_LETTER = Pattern.compile("[\\u0980-\\u09FF]");
    private static final Pattern DANDA = Pattern.compile("[\\u0964\\u0965]");

    private final PhraseStore store;

    public PhraseLogic(final PhraseStore store) {
        this.store = store;
    }

    public Phrase create(final Phrase input) {
        if (input.getId() != null) {
            throw new PhraseRefused(PhraseRefused.INVALID_PHRASE, Constants.Messages.UserProvidedIdForbidden(input.getId()));
        }
        final Phrase phrase = cleaned(input);
        if (store.getByText(phrase.getText()) != null) {
            throw new PhraseRefused(PhraseRefused.PHRASE_EXISTS, "A phrase with this text exists: " + phrase.getText());
        }
        phrase.setId(String.format("%s-%s", Constants.PREFIX_PHRASE_ID, UUID.randomUUID()));
        store.create(phrase);
        log.debug("create phrase id:" + phrase.getId());
        return phrase;
    }

    public Phrase get(final String id) {
        final Phrase phrase = store.getById(id);
        if (phrase == null) {
            throw new EntityDoesNotExist(Constants.Messages.EntityNotFound(id));
        }
        return phrase;
    }

    /** Replaces everything except the id. */
    public Phrase update(final String id, final Phrase input) {
        get(id);
        final Phrase phrase = cleaned(input);
        final Phrase sameText = store.getByText(phrase.getText());
        if (sameText != null && !sameText.getId().equals(id)) {
            throw new PhraseRefused(PhraseRefused.PHRASE_EXISTS, "A phrase with this text exists: " + phrase.getText());
        }
        phrase.setId(id);
        return store.update(phrase);
    }

    public void delete(final String id) {
        get(id);
        store.delete(id);
    }

    /**
     * Phrases whose text or one of whose words starts with what was typed, best first: the text
     * itself starting with it, then shorter texts, then dictionary order.
     */
    public List<PhraseSummary> search(final String query, final PhraseKind kind) {
        final String q = BanglaUtil.normalize(query == null ? "" : query.trim());
        if (q.isEmpty()) {
            return new ArrayList<>();
        }
        return store.searchByPrefix(q, kind, Constants.PHRASE_CANDIDATE_LIMIT).stream()
            .sorted(Comparator.<Phrase>comparingInt(p -> p.getText().equals(q) ? 0 : p.getText().startsWith(q) ? 1 : 2)
                .thenComparingInt(p -> p.getText().length())
                .thenComparing(Phrase::getText))
            .limit(Constants.PHRASE_SEARCH_LIMIT)
            .map(PhraseSummary::of)
            .collect(Collectors.toList());
    }

    /** Phrases that contain the word, shortest first (for a word's page). */
    public List<PhraseSummary> withWord(final String word, final PhraseKind kind) {
        final String w = BanglaUtil.normalize(word == null ? "" : word.trim());
        if (w.isEmpty()) {
            return new ArrayList<>();
        }
        return store.withWord(w, kind, Constants.PHRASE_CANDIDATE_LIMIT).stream()
            .sorted(Comparator.<Phrase>comparingInt(p -> p.getText().length()).thenComparing(Phrase::getText))
            .limit(Constants.PHRASE_SEARCH_LIMIT)
            .map(PhraseSummary::of)
            .collect(Collectors.toList());
    }

    /** The phrase of the day: the same for everyone on a UTC date, a different one each day. */
    public Phrase ofTheDay(final PhraseKind kind, final java.time.LocalDate dateUtc) {
        return atIndex(kind, total -> dateUtc.toEpochDay() % total);
    }

    /** A random phrase of this kind (either kind when null), for the random button. */
    public Phrase random(final PhraseKind kind) {
        return atIndex(kind, total -> java.util.concurrent.ThreadLocalRandom.current().nextLong(total));
    }

    private Phrase atIndex(final PhraseKind kind, final java.util.function.LongUnaryOperator pick) {
        final long total = store.count(kind);
        if (total == 0) {
            throw new EntityDoesNotExist("No phrases of kind " + kind);
        }
        final int index = (int) pick.applyAsLong(total);
        final Phrase phrase = store.getAtIndex(kind, index);
        if (phrase == null) {
            throw new EntityDoesNotExist("No phrase at index " + index);
        }
        return phrase;
    }

    public long count(final PhraseKind kind) {
        return store.count(kind);
    }

    /** The words of a phrase, NFC, in order, each once. */
    public static List<String> wordsOf(final String text) {
        final Set<String> words = new LinkedHashSet<>();
        for (final String part : WORD_SEPARATORS.split(BanglaUtil.normalize(text))) {
            if (!part.isEmpty()) {
                words.add(part);
            }
        }
        return new ArrayList<>(words);
    }

    /** Trimmed NFC copy with empty items dropped; refuses what the collection's schema would refuse. */
    private static Phrase cleaned(final Phrase in) {
        final String text = clean(in.getText());
        // । and ॥ sit in the Devanagari block but are Bengali's full stops
        if (!BENGALI_LETTER.matcher(text).find() || BanglaUtil.containsForeignScript(DANDA.matcher(text).replaceAll(""))) {
            throw new PhraseRefused(PhraseRefused.INVALID_PHRASE, "text is required and must be Bengali");
        }
        if (in.getKind() == null) {
            throw new PhraseRefused(PhraseRefused.INVALID_PHRASE, "kind is required: IDIOM or PROVERB");
        }
        final List<PhraseMeaning> meanings = new ArrayList<>();
        if (in.getMeanings() != null) {
            for (final PhraseMeaning m : in.getMeanings()) {
                if (m != null && !clean(m.getText()).isEmpty()) {
                    meanings.add(new PhraseMeaning(clean(m.getText()), clean(m.getSource())));
                }
            }
        }
        if (meanings.isEmpty()) {
            throw new PhraseRefused(PhraseRefused.INVALID_PHRASE, "at least one meaning is required");
        }
        final List<PhraseSource> sources = new ArrayList<>();
        if (in.getSources() != null) {
            for (final PhraseSource s : in.getSources()) {
                if (s != null && !clean(s.getName()).isEmpty()) {
                    sources.add(new PhraseSource(clean(s.getName()), clean(s.getUrl()), clean(s.getLicense())));
                }
            }
        }
        return Phrase.builder()
            .text(text)
            .kind(in.getKind())
            .meanings(meanings)
            .literalMeaning(clean(in.getLiteralMeaning()))
            .examples(cleanList(in.getExamples()))
            .variants(cleanList(in.getVariants()).stream().filter(v -> !v.equals(text)).collect(Collectors.toList()))
            .words(wordsOf(text))
            .sources(sources)
            .build();
    }

    private static String clean(final String s) {
        return s == null ? "" : BanglaUtil.normalize(s.trim());
    }

    private static List<String> cleanList(final List<String> items) {
        final Set<String> out = new LinkedHashSet<>();
        if (items != null) {
            for (final String s : items) {
                if (!clean(s).isEmpty()) {
                    out.add(clean(s));
                }
            }
        }
        return new ArrayList<>(out);
    }
}
