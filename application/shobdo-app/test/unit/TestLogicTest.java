package unit;

import exceptions.EntityDoesNotExist;
import exceptions.NoTestAvailable;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import utilities.Constants;
import word.stores.WordStore;
import wordtest.TestLogic;
import wordtest.objects.StoredTest;
import wordtest.objects.TestOption;
import wordtest.objects.TestQuestion;
import wordtest.objects.TestSummary;
import wordtest.stores.TestStore;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class TestLogicTest {

    private static final long NOW = 1_800_000_000_000L;
    private static final String TEST_ID = "WT-existing";

    private TestStore testStore;
    private WordStore wordStore;
    private TestLogic testLogic;

    @Before
    public void setup() {
        testStore = mock(TestStore.class);
        wordStore = mock(WordStore.class);
        when(testStore.create(any(StoredTest.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(testStore.update(any(StoredTest.class))).thenAnswer(invocation -> invocation.getArgument(0));
        testLogic = new TestLogic(
            testStore, wordStore, Clock.fixed(Instant.ofEpochMilli(NOW), ZoneOffset.UTC), new Random(1));
    }

    private static List<TestQuestion> validQuestions() {
        return WordTestFixtures.questions(Constants.TEST_QUESTION_COUNT);
    }

    private void assertRejected(final List<TestQuestion> questions) {
        try {
            testLogic.createTest(questions);
            fail("expected the questions to be rejected");
        } catch (IllegalArgumentException expected) {
            verify(testStore, never()).create(any(StoredTest.class));
        }
    }

    /* Create */

    @Test
    public void createTest_validQuestions_storesTheTestWithIdTimeAndNumberedQuestions() {
        final List<TestQuestion> questions = validQuestions();
        questions.get(0).setId("mine");

        final StoredTest created = testLogic.createTest(questions);

        final ArgumentCaptor<StoredTest> stored = ArgumentCaptor.forClass(StoredTest.class);
        verify(testStore, times(1)).create(stored.capture());
        assertSame(created, stored.getValue());
        assertTrue(created.getId().startsWith("WT-"));
        assertEquals(NOW, created.getCreatedAt());
        assertEquals(40, created.getQuestions().size());
        assertEquals("Q1", created.getQuestions().get(0).getId());
        assertEquals("Q40", created.getQuestions().get(39).getId());
        assertEquals(WordTestFixtures.spelling(1), created.getQuestions().get(0).getSpelling());
        assertEquals(WordTestFixtures.correctOptionId(1), created.getQuestions().get(0).getCorrectOptionId());
        assertEquals(questions.get(0).getOptions(), created.getQuestions().get(0).getOptions());
    }

    @Test
    public void createTest_twoTests_getDifferentIds() {
        assertNotEquals(testLogic.createTest(validQuestions()).getId(), testLogic.createTest(validQuestions()).getId());
    }

    @Test
    public void createTest_wrongNumberOfQuestions_rejected() {
        assertRejected(WordTestFixtures.questions(39));
        assertRejected(WordTestFixtures.questions(41));
        assertRejected(null);
    }

    @Test
    public void createTest_questionWithoutSpelling_rejected() {
        final List<TestQuestion> questions = validQuestions();
        questions.get(5).setSpelling("  ");
        assertRejected(questions);
    }

    @Test
    public void createTest_questionWithoutFourOptions_rejected() {
        final List<TestQuestion> three = validQuestions();
        three.get(5).getOptions().remove(3);
        assertRejected(three);

        final List<TestQuestion> five = validQuestions();
        five.get(5).getOptions().add(new TestOption("E", "পঞ্চম একটি বিকল্প"));
        assertRejected(five);

        final List<TestQuestion> none = validQuestions();
        none.get(5).setOptions(null);
        assertRejected(none);
    }

    @Test
    public void createTest_optionWithoutText_rejected() {
        final List<TestQuestion> questions = validQuestions();
        questions.get(5).getOptions().get(2).setText(" ");
        assertRejected(questions);
    }

    @Test
    public void createTest_twoOptionsWithTheSameText_rejected() {
        final List<TestQuestion> questions = validQuestions();
        final List<TestOption> options = questions.get(5).getOptions();
        options.get(2).setText(" " + options.get(0).getText() + " ");
        assertRejected(questions);
    }

    @Test
    public void createTest_optionIdsNotAToDInOrder_rejected() {
        final List<TestQuestion> questions = validQuestions();
        questions.get(5).getOptions().get(0).setId("B");
        questions.get(5).getOptions().get(1).setId("A");
        assertRejected(questions);
    }

    @Test
    public void createTest_correctOptionIsNotOneOfTheOptions_rejected() {
        final List<TestQuestion> unknown = validQuestions();
        unknown.get(5).setCorrectOptionId("E");
        assertRejected(unknown);

        final List<TestQuestion> missing = validQuestions();
        missing.get(5).setCorrectOptionId(null);
        assertRejected(missing);
    }

    /* Read */

    @Test
    public void getTest_exists_returnsIt() {
        final StoredTest test = WordTestFixtures.storedTest(TEST_ID, 40);
        when(testStore.getById(TEST_ID)).thenReturn(test);

        assertSame(test, testLogic.getTest(TEST_ID));
    }

    @Test(expected = EntityDoesNotExist.class)
    public void getTest_missingOrDeleted_throwsNotFound() {
        when(testStore.getById(TEST_ID)).thenReturn(null);

        testLogic.getTest(TEST_ID);
    }

    @Test
    public void getTestOfAttempt_deletedTest_isStillReturned() {
        final StoredTest test = WordTestFixtures.storedTest(TEST_ID, 40);
        when(testStore.getById(TEST_ID)).thenReturn(null);
        when(testStore.getByIdAnyStatus(TEST_ID)).thenReturn(test);

        assertSame(test, testLogic.getTestOfAttempt(TEST_ID));
    }

    @Test(expected = EntityDoesNotExist.class)
    public void getTestOfAttempt_neverExisted_throwsNotFound() {
        testLogic.getTestOfAttempt(TEST_ID);
    }

    @Test
    public void listTests_returnsWhatTheStoreHas() {
        final List<TestSummary> summaries = Arrays.asList(new TestSummary("WT-1", 2L, 40), new TestSummary("WT-2", 1L, 40));
        when(testStore.list(anyInt())).thenReturn(summaries);

        assertEquals(summaries, testLogic.listTests());
    }

    @Test
    public void getRandomTest_bankHasTests_returnsTheStoresPick() {
        final StoredTest test = WordTestFixtures.storedTest(TEST_ID, 40);
        when(testStore.getRandom()).thenReturn(test);

        assertSame(test, testLogic.getRandomTest());
    }

    @Test(expected = NoTestAvailable.class)
    public void getRandomTest_emptyBank_throwsNoTestAvailable() {
        when(testStore.getRandom()).thenReturn(null);

        testLogic.getRandomTest();
    }

    /* Update */

    @Test
    public void updateTest_validQuestions_replacesTheQuestionsAndKeepsIdAndTime() {
        when(testStore.getById(TEST_ID)).thenReturn(WordTestFixtures.storedTest(TEST_ID, 40));
        final List<TestQuestion> questions = validQuestions();
        questions.get(0).setSpelling("নতুন");

        final StoredTest updated = testLogic.updateTest(TEST_ID, questions);

        final ArgumentCaptor<StoredTest> stored = ArgumentCaptor.forClass(StoredTest.class);
        verify(testStore, times(1)).update(stored.capture());
        assertSame(updated, stored.getValue());
        assertEquals(TEST_ID, updated.getId());
        assertEquals(1000L, updated.getCreatedAt());
        assertEquals("নতুন", updated.getQuestions().get(0).getSpelling());
        assertEquals("Q1", updated.getQuestions().get(0).getId());
    }

    @Test
    public void updateTest_invalidQuestions_rejectedAndNothingStored() {
        when(testStore.getById(TEST_ID)).thenReturn(WordTestFixtures.storedTest(TEST_ID, 40));

        try {
            testLogic.updateTest(TEST_ID, WordTestFixtures.questions(3));
            fail("expected the questions to be rejected");
        } catch (IllegalArgumentException expected) {
            verify(testStore, never()).update(any(StoredTest.class));
        }
    }

    @Test
    public void updateTest_missingTest_throwsNotFoundAndStoresNothing() {
        try {
            testLogic.updateTest(TEST_ID, validQuestions());
            fail("expected not found");
        } catch (EntityDoesNotExist expected) {
            verify(testStore, never()).update(any(StoredTest.class));
        }
    }

    /* Delete */

    @Test
    public void deleteTest_exists_deletesIt() {
        when(testStore.getById(TEST_ID)).thenReturn(WordTestFixtures.storedTest(TEST_ID, 40));

        testLogic.deleteTest(TEST_ID);

        verify(testStore, times(1)).delete(TEST_ID);
    }

    @Test
    public void deleteTest_missingTest_throwsNotFoundAndDeletesNothing() {
        try {
            testLogic.deleteTest(TEST_ID);
            fail("expected not found");
        } catch (EntityDoesNotExist expected) {
            verify(testStore, never()).delete(anyString());
        }
    }

    /* Generate */

    @Test
    public void generate_enoughWords_storesThatManyValidTestsBuiltFromRandomWords() {
        when(wordStore.getRandomWords(Constants.TEST_WORD_POOL_SIZE)).thenReturn(WordTestFixtures.usableWords(100));

        final List<TestSummary> created = testLogic.generate(3);

        final ArgumentCaptor<StoredTest> stored = ArgumentCaptor.forClass(StoredTest.class);
        verify(testStore, times(3)).create(stored.capture());
        verify(wordStore, times(3)).getRandomWords(Constants.TEST_WORD_POOL_SIZE);
        assertEquals(3, created.size());
        for (int i = 0; i < 3; i++) {
            final StoredTest test = stored.getAllValues().get(i);
            assertEquals(new TestSummary(test.getId(), NOW, 40), created.get(i));
            assertEquals(40, test.getQuestions().size());
            assertEquals("Q1", test.getQuestions().get(0).getId());
            for (final TestQuestion question : test.getQuestions()) {
                assertEquals(4, question.getOptions().stream().map(TestOption::getText).distinct().count());
            }
        }
        assertEquals(3, new HashSet<>(created.stream().map(TestSummary::getId).collect(Collectors.toList())).size());
    }

    @Test
    public void generate_tooFewUsableWords_stopsAndStoresNothing() {
        when(wordStore.getRandomWords(anyInt())).thenReturn(WordTestFixtures.usableWords(10));

        final List<TestSummary> created = testLogic.generate(5);

        assertTrue(created.isEmpty());
        verify(testStore, never()).create(any(StoredTest.class));
        verify(wordStore, times(1)).getRandomWords(anyInt());
    }

    @Test
    public void generate_countOutOfRange_rejectedBeforeReadingAnyWord() {
        for (final int count : new int[] {0, -1, Constants.TEST_BANK_TARGET + 1}) {
            try {
                testLogic.generate(count);
                fail("expected count " + count + " to be rejected");
            } catch (IllegalArgumentException expected) {
                verify(wordStore, never()).getRandomWords(anyInt());
            }
        }
    }

    @Test
    public void generate_largestAllowedCount_accepted() {
        when(wordStore.getRandomWords(anyInt())).thenReturn(new ArrayList<>());

        assertTrue(testLogic.generate(Constants.TEST_BANK_TARGET).isEmpty());
        assertTrue(testLogic.generate(1).isEmpty());
    }

    /* The bank */

    @Test
    public void ensureBank_someTestsMissing_addsOnlyTheMissingOnes() {
        when(testStore.countActive()).thenReturn(47L);
        when(wordStore.getRandomWords(anyInt())).thenReturn(WordTestFixtures.usableWords(100));

        assertEquals(3, testLogic.ensureBank(50));

        verify(testStore, times(3)).create(any(StoredTest.class));
    }

    @Test
    public void ensureBank_emptyBank_fillsItToTheTarget() {
        when(testStore.countActive()).thenReturn(0L);
        when(wordStore.getRandomWords(anyInt())).thenReturn(WordTestFixtures.usableWords(100));

        assertEquals(50, testLogic.ensureBank(50));

        verify(testStore, times(50)).create(any(StoredTest.class));
    }

    @Test
    public void ensureBank_bankFullOrOverfull_addsNothingAndReadsNoWords() {
        when(testStore.countActive()).thenReturn(50L).thenReturn(60L);

        assertEquals(0, testLogic.ensureBank(50));
        assertEquals(0, testLogic.ensureBank(50));

        verify(testStore, never()).create(any(StoredTest.class));
        verify(wordStore, never()).getRandomWords(anyInt());
    }
}
