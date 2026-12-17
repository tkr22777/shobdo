package unit;

import exceptions.EntityDoesNotExist;
import exceptions.PhraseRefused;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import phrase.PhraseLogic;
import phrase.objects.Phrase;
import phrase.objects.PhraseKind;
import phrase.objects.PhraseMeaning;
import phrase.objects.PhraseSource;
import phrase.objects.PhraseSummary;
import phrase.stores.PhraseStore;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class PhraseLogicTest {

    private PhraseStore store;
    private PhraseLogic logic;

    @Before
    public void setup() {
        store = mock(PhraseStore.class);
        when(store.create(any(Phrase.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(store.update(any(Phrase.class))).thenAnswer(invocation -> invocation.getArgument(0));
        logic = new PhraseLogic(store);
    }

    private static Phrase input(final String text, final PhraseKind kind, final String... meanings) {
        return Phrase.builder()
            .text(text)
            .kind(kind)
            .meanings(Arrays.stream(meanings).map(m -> new PhraseMeaning(m, "bn.wiktionary")).collect(Collectors.toList()))
            .examples(Arrays.asList("উদাহরণ এক", " ", "উদাহরণ এক"))
            .variants(Arrays.asList(text, "অন্য রূপ"))
            .sources(Collections.singletonList(new PhraseSource("bn.wiktionary", "https://bn.wiktionary.org", "CC BY-SA 4.0")))
            .build();
    }

    private static Phrase stored(final String id, final String text) {
        final Phrase p = input(text, PhraseKind.IDIOM, "অর্থ");
        p.setId(id);
        return p;
    }

    private static void assertRefused(final Runnable action, final String code) {
        try {
            action.run();
            fail("expected PhraseRefused " + code);
        } catch (PhraseRefused ex) {
            assertEquals(code, ex.getCode());
        }
    }

    @Test
    public void create_storesACleanedCopyWithIdAndWords() {
        final Phrase created = logic.create(input("  অমাবস্যার চাঁদ ", PhraseKind.IDIOM, "দুর্লভ বস্তু", " "));
        assertTrue(created.getId().startsWith("PHR-"));
        assertEquals("অমাবস্যার চাঁদ", created.getText());
        assertEquals(1, created.getMeanings().size());                       // the blank meaning is dropped
        assertEquals(Collections.singletonList("উদাহরণ এক"), created.getExamples()); // blanks and repeats dropped
        assertEquals(Collections.singletonList("অন্য রূপ"), created.getVariants()); // the text itself is not a variant
        assertEquals(Arrays.asList("অমাবস্যার", "চাঁদ"), created.getWords());
        verify(store).create(created);
    }

    @Test
    public void create_refusesWhatTheSchemaWouldRefuse() {
        assertRefused(() -> logic.create(input(" ", PhraseKind.IDIOM, "অর্থ")), PhraseRefused.INVALID_PHRASE);
        assertRefused(() -> logic.create(input("hello world", PhraseKind.IDIOM, "অর্থ")), PhraseRefused.INVALID_PHRASE);
        assertRefused(() -> logic.create(input("কলুর বলদ", null, "অর্থ")), PhraseRefused.INVALID_PHRASE);
        assertRefused(() -> logic.create(input("কলুর বলদ", PhraseKind.IDIOM)), PhraseRefused.INVALID_PHRASE);
        verify(store, never()).create(any(Phrase.class));
    }

    @Test
    public void create_acceptsBengaliFullStops() {
        final Phrase created = logic.create(input("যত গর্জে তত বর্ষে না। কথা কম কাজ বেশি॥", PhraseKind.PROVERB, "অর্থ"));
        assertEquals("যত গর্জে তত বর্ষে না। কথা কম কাজ বেশি॥", created.getText());
    }

    @Test
    public void create_withAnIdFromTheClient_isRefused() {
        final Phrase in = input("কলুর বলদ", PhraseKind.IDIOM, "অর্থ");
        in.setId("PHR-mine");
        assertRefused(() -> logic.create(in), PhraseRefused.INVALID_PHRASE);
    }

    @Test
    public void create_sameTextAsAnActivePhrase_isRefused() {
        when(store.getByText("কলুর বলদ")).thenReturn(stored("PHR-1", "কলুর বলদ"));
        assertRefused(() -> logic.create(input("কলুর বলদ", PhraseKind.IDIOM, "অর্থ")), PhraseRefused.PHRASE_EXISTS);
    }

    @Test
    public void update_keepsTheIdAndRefusesATextTakenByAnother() {
        when(store.getById("PHR-1")).thenReturn(stored("PHR-1", "কলুর বলদ"));
        final Phrase updated = logic.update("PHR-1", input("কলুর বলদ", PhraseKind.PROVERB, "নতুন অর্থ"));
        assertEquals("PHR-1", updated.getId());
        assertEquals(PhraseKind.PROVERB, updated.getKind());

        when(store.getByText("শাঁখের করাত")).thenReturn(stored("PHR-2", "শাঁখের করাত"));
        assertRefused(() -> logic.update("PHR-1", input("শাঁখের করাত", PhraseKind.IDIOM, "অর্থ")), PhraseRefused.PHRASE_EXISTS);
    }

    @Test(expected = EntityDoesNotExist.class)
    public void get_unknownId_doesNotExist() {
        logic.get("PHR-missing");
    }

    @Test(expected = EntityDoesNotExist.class)
    public void delete_unknownId_doesNotExist() {
        logic.delete("PHR-missing");
    }

    @Test
    public void search_ranksTextStartingWithTheQueryFirstThenShorter() {
        when(store.searchByPrefix(eq("মাথা"), eq(null), anyInt())).thenReturn(Arrays.asList(
            stored("PHR-1", "লজ্জায় মাথা কাটা যাওয়া"),   // only a word starts with it
            stored("PHR-2", "মাথা গরম করা"),
            stored("PHR-3", "মাথা")));
        final List<String> texts = logic.search(" মাথা ", null).stream().map(PhraseSummary::getText).collect(Collectors.toList());
        assertEquals(Arrays.asList("মাথা", "মাথা গরম করা", "লজ্জায় মাথা কাটা যাওয়া"), texts);
    }

    @Test
    public void search_emptyQuery_asksNothing() {
        assertTrue(logic.search("  ", PhraseKind.IDIOM).isEmpty());
        verify(store, never()).searchByPrefix(any(), any(), anyInt());
    }

    @Test
    public void summary_carriesTheFirstMeaning() {
        when(store.withWord(eq("বলদ"), eq(PhraseKind.IDIOM), anyInt()))
            .thenReturn(Collections.singletonList(stored("PHR-1", "কলুর বলদ")));
        final PhraseSummary s = logic.withWord("বলদ", PhraseKind.IDIOM).get(0);
        assertEquals("অর্থ", s.getMeaning());
        assertEquals(PhraseKind.IDIOM, s.getKind());
    }

    @Test
    public void ofTheDay_sameAllDay_nextOneTomorrow_wrapsAround() {
        when(store.count(PhraseKind.IDIOM)).thenReturn(3L);
        when(store.getAtIndex(eq(PhraseKind.IDIOM), anyInt()))
            .thenAnswer(inv -> stored("PHR-" + inv.getArgument(1), "বাগধারা " + inv.getArgument(1)));
        final java.time.LocalDate day = java.time.LocalDate.ofEpochDay(30); // 30 % 3 = 0
        assertEquals("PHR-0", logic.ofTheDay(PhraseKind.IDIOM, day).getId());
        assertEquals("PHR-0", logic.ofTheDay(PhraseKind.IDIOM, day).getId());
        assertEquals("PHR-1", logic.ofTheDay(PhraseKind.IDIOM, day.plusDays(1)).getId());
        assertEquals("PHR-0", logic.ofTheDay(PhraseKind.IDIOM, day.plusDays(3)).getId());
    }

    @Test(expected = EntityDoesNotExist.class)
    public void ofTheDay_noPhrases_doesNotExist() {
        when(store.count(PhraseKind.PROVERB)).thenReturn(0L);
        logic.ofTheDay(PhraseKind.PROVERB, java.time.LocalDate.ofEpochDay(1));
    }

    @Test
    public void random_picksAnIndexWithinTheKind() {
        when(store.count(PhraseKind.PROVERB)).thenReturn(5L);
        when(store.getAtIndex(eq(PhraseKind.PROVERB), anyInt()))
            .thenAnswer(inv -> stored("PHR-" + inv.getArgument(1), "প্রবাদ " + inv.getArgument(1)));
        for (int i = 0; i < 50; i++) {
            final int index = Integer.parseInt(logic.random(PhraseKind.PROVERB).getId().substring(4));
            assertTrue(index >= 0 && index < 5);
        }
    }

    @Test(expected = EntityDoesNotExist.class)
    public void random_noPhrases_doesNotExist() {
        when(store.count(PhraseKind.IDIOM)).thenReturn(0L);
        logic.random(PhraseKind.IDIOM);
    }

    @Test
    public void wordsOf_splitsOnSpacesAndPunctuation() {
        assertEquals(Arrays.asList("ঘরের", "শত্রু", "বিভীষণ"), PhraseLogic.wordsOf("ঘরের শত্রু, বিভীষণ।"));
        assertEquals(Arrays.asList("ধরি", "মাছ", "না", "ছুঁই", "পানি"), PhraseLogic.wordsOf("ধরি মাছ না ছুঁই পানি"));
        assertEquals(Arrays.asList("বাঘে", "গরুতে"), PhraseLogic.wordsOf("বাঘে-গরুতে"));
    }
}
