package phrase.stores;

import phrase.objects.Phrase;
import phrase.objects.PhraseKind;

import java.util.List;

public interface PhraseStore {
    Phrase create(Phrase phrase);
    /** The ACTIVE phrase with this id, or null. */
    Phrase getById(String id);
    /** The ACTIVE phrase with exactly this text, or null. */
    Phrase getByText(String text);
    Phrase update(Phrase phrase);
    /** Soft delete: the document stays with status DELETED. */
    void delete(String id);
    /** ACTIVE phrases whose text, or one of whose words, starts with the prefix; kind null = both. */
    List<Phrase> searchByPrefix(String prefix, PhraseKind kind, int limit);
    /** ACTIVE phrases that contain this exact word; kind null = both. */
    List<Phrase> withWord(String word, PhraseKind kind, int limit);
    long count(PhraseKind kind);
    /** The ACTIVE phrase of this kind at this position in text order, or null. */
    Phrase getAtIndex(PhraseKind kind, int index);
}
