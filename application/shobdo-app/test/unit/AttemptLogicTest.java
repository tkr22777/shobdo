package unit;

import common.objects.EntityStatus;
import exceptions.AttemptRefused;
import exceptions.EntityDoesNotExist;
import exceptions.NoTestAvailable;
import org.bson.Document;
import org.junit.Before;
import org.junit.Test;
import testattempt.AttemptLogic;
import testattempt.objects.AnswerResult;
import testattempt.objects.Attempt;
import testattempt.objects.AttemptAnswer;
import testattempt.objects.AttemptScore;
import testattempt.objects.AttemptState;
import testattempt.objects.AttemptView;
import testattempt.objects.QuestionView;
import testattempt.stores.AttemptStore;
import testattempt.stores.AttemptStoreMongoImpl;
import word.stores.WordStore;
import wordtest.TestLogic;
import wordtest.objects.StoredTest;
import wordtest.stores.TestStore;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static unit.WordTestFixtures.correctOptionId;
import static unit.WordTestFixtures.wrongOptionId;

public class AttemptLogicTest {

    private static final long START = 1_800_000_000_000L;
    private static final long DURATION_MS = 120_000L;
    private static final long GRACE_MS = 2_000L;
    private static final String TEST_ID = "WT-the-test";
    private static final String USER_A = "USR-a";
    private static final String USER_B = "USR-b";
    private static final String VISITOR = null;

    private MutableClock clock;
    private InMemoryAttemptStore attemptStore;
    private TestStore testStore;
    private AttemptLogic attemptLogic;

    @Before
    public void setup() {
        clock = new MutableClock(START);
        attemptStore = new InMemoryAttemptStore();
        testStore = mock(TestStore.class);
        final StoredTest test = WordTestFixtures.storedTest(TEST_ID, 40);
        when(testStore.getRandom()).thenReturn(test);
        when(testStore.getByIdAnyStatus(TEST_ID)).thenReturn(test);
        final TestLogic testLogic = new TestLogic(testStore, mock(WordStore.class), clock, new Random(1));
        attemptLogic = new AttemptLogic(attemptStore, testLogic, clock);
    }

    private String startAs(final String userId) {
        return attemptLogic.start(userId).getId();
    }

    private AnswerResult answerRight(final String attemptId, final String userId, final int questionNumber) {
        return attemptLogic.answer(attemptId, userId, "Q" + questionNumber, correctOptionId(questionNumber));
    }

    private AnswerResult answerWrong(final String attemptId, final String userId, final int questionNumber) {
        return attemptLogic.answer(attemptId, userId, "Q" + questionNumber, wrongOptionId(questionNumber));
    }

    private void assertRefused(final String code, final Runnable action) {
        try {
            action.run();
            fail("expected the request to be refused with " + code);
        } catch (AttemptRefused refused) {
            assertEquals(code, refused.getCode());
        }
    }

    private void assertNotFound(final Runnable action) {
        try {
            action.run();
            fail("expected not found");
        } catch (EntityDoesNotExist expected) {
            // as expected
        }
    }

    private static QuestionView question(final AttemptView view, final int questionNumber) {
        return view.getQuestions().get(questionNumber - 1);
    }

    /* Start */

    @Test
    public void start_visitor_returnsTheQuestionsWithoutAnyAnswerAndTheServersTimes() {
        final AttemptView view = attemptLogic.start(VISITOR);

        assertTrue(view.getId().startsWith("WTA-"));
        assertEquals(TEST_ID, view.getTestId());
        assertEquals(AttemptState.IN_PROGRESS, view.getState());
        assertEquals(START, view.getServerNow());
        assertEquals(START, view.getStartedAt());
        assertEquals(START + DURATION_MS, view.getExpiresAt());
        assertNull(view.getFinishedAt());
        assertEquals(120, view.getSecondsLeft());
        assertEquals(new AttemptScore(0, 0, 40, 40), view.getScore());
        assertEquals(40, view.getQuestions().size());
        for (final QuestionView question : view.getQuestions()) {
            assertNull(question.getCorrectOptionId());
            assertNull(question.getCorrect());
            assertNull(question.getSelectedOptionId());
            assertEquals(4, question.getOptions().size());
        }
        assertEquals("Q1", question(view, 1).getId());
        assertEquals(WordTestFixtures.spelling(1), question(view, 1).getSpelling());
    }

    @Test
    public void start_visitor_storesAnAttemptWithoutUser() {
        final String id = startAs(VISITOR);

        final Attempt stored = attemptStore.getById(id);
        assertNull(stored.getUserId());
        assertEquals(TEST_ID, stored.getTestId());
        assertEquals(AttemptState.IN_PROGRESS, stored.getState());
        assertEquals(START + DURATION_MS, stored.getExpiresAt());
        assertEquals(40, stored.getQuestionCount());
    }

    @Test
    public void start_signedIn_storesTheUser() {
        assertEquals(USER_A, attemptStore.getById(startAs(USER_A)).getUserId());
    }

    @Test
    public void start_twice_givesDifferentIds() {
        assertNotEquals(startAs(VISITOR), startAs(VISITOR));
    }

    @Test
    public void start_emptyBank_throwsNoTestAvailableAndStoresNothing() {
        when(testStore.getRandom()).thenReturn(null);

        try {
            attemptLogic.start(VISITOR);
            fail("expected no test available");
        } catch (NoTestAvailable expected) {
            assertTrue(attemptStore.documents.isEmpty());
        }
    }

    /* Answer */

    @Test
    public void answer_rightOption_isCorrectAndCounted() {
        final String id = startAs(VISITOR);
        clock.advance(30_500);

        final AnswerResult result = answerRight(id, VISITOR, 3);

        assertTrue(result.isCorrect());
        assertEquals("Q3", result.getQuestionId());
        assertEquals(correctOptionId(3), result.getSelectedOptionId());
        assertEquals(correctOptionId(3), result.getCorrectOptionId());
        assertEquals(new AttemptScore(1, 0, 39, 40), result.getScore());
        assertEquals(89, result.getSecondsLeft());
        assertEquals(START + 30_500, result.getServerNow());
    }

    @Test
    public void answer_wrongOption_isNotCorrectAndShowsTheRightOne() {
        final String id = startAs(VISITOR);

        final AnswerResult result = answerWrong(id, VISITOR, 3);

        assertFalse(result.isCorrect());
        assertEquals(wrongOptionId(3), result.getSelectedOptionId());
        assertEquals(correctOptionId(3), result.getCorrectOptionId());
        assertEquals(new AttemptScore(0, 1, 39, 40), result.getScore());
    }

    @Test
    public void answer_severalQuestions_scoreAddsUpAndIsStored() {
        final String id = startAs(VISITOR);

        answerRight(id, VISITOR, 1);
        answerWrong(id, VISITOR, 2);
        final AnswerResult last = answerRight(id, VISITOR, 3);

        assertEquals(new AttemptScore(2, 1, 37, 40), last.getScore());
        final Attempt stored = attemptStore.getById(id);
        assertEquals(new AttemptScore(2, 1, 37, 40), stored.getScore());
        assertEquals(Arrays.asList("Q1", "Q2", "Q3"), new ArrayList<>(stored.getAnswers().keySet()));
        assertEquals(new AttemptAnswer(wrongOptionId(2), false, START), stored.getAnswers().get("Q2"));
    }

    @Test
    public void answer_sameQuestionAgain_isRefusedAndTheFirstAnswerStays() {
        final String id = startAs(VISITOR);
        answerWrong(id, VISITOR, 3);

        assertRefused(AttemptRefused.ALREADY_ANSWERED, () -> answerRight(id, VISITOR, 3));
        assertRefused(AttemptRefused.ALREADY_ANSWERED, () -> answerWrong(id, VISITOR, 3));

        final Attempt stored = attemptStore.getById(id);
        assertEquals(wrongOptionId(3), stored.getAnswers().get("Q3").getOptionId());
        assertEquals(new AttemptScore(0, 1, 39, 40), stored.getScore());
    }

    @Test
    public void answer_twoRequestsAtTheSameTime_onlyOneIsAccepted() throws InterruptedException {
        final String id = startAs(VISITOR);
        attemptStore.readDelayMillis = 200;
        final CountDownLatch start = new CountDownLatch(1);
        final AtomicInteger accepted = new AtomicInteger();
        final AtomicInteger refused = new AtomicInteger();
        final List<Thread> threads = new ArrayList<>();
        for (final String optionId : Arrays.asList("A", "B")) {
            final Thread thread = new Thread(() -> {
                try {
                    start.await();
                    attemptLogic.answer(id, VISITOR, "Q1", optionId);
                    accepted.incrementAndGet();
                } catch (AttemptRefused ex) {
                    refused.incrementAndGet();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            });
            threads.add(thread);
            thread.start();
        }
        start.countDown();
        for (final Thread thread : threads) {
            thread.join(TimeUnit.SECONDS.toMillis(5));
        }

        assertEquals(1, accepted.get());
        assertEquals(1, refused.get());
        assertEquals(1, attemptStore.getById(id).getAnswers().size());
    }

    @Test(expected = IllegalArgumentException.class)
    public void answer_unknownQuestion_rejected() {
        attemptLogic.answer(startAs(VISITOR), VISITOR, "Q41", "A");
    }

    @Test
    public void answer_unknownOption_rejectedAndNothingStored() {
        final String id = startAs(VISITOR);

        try {
            attemptLogic.answer(id, VISITOR, "Q1", "E");
            fail("expected the option to be rejected");
        } catch (IllegalArgumentException expected) {
            assertTrue(attemptStore.getById(id).getAnswers().isEmpty());
        }
    }

    @Test(expected = EntityDoesNotExist.class)
    public void answer_unknownAttempt_throwsNotFound() {
        attemptLogic.answer("WTA-no-such-attempt", VISITOR, "Q1", "A");
    }

    /* Time: decided by the server's clock */

    @Test
    public void answer_atTheLastMomentOfTheGracePeriod_isAccepted() {
        final String id = startAs(VISITOR);
        clock.set(START + DURATION_MS + GRACE_MS);

        final AnswerResult result = answerRight(id, VISITOR, 1);

        assertTrue(result.isCorrect());
        assertEquals(0, result.getSecondsLeft());
    }

    @Test
    public void answer_afterTheGracePeriod_isRefusedAndTheAttemptEndsAtItsExpiry() {
        final String id = startAs(VISITOR);
        answerRight(id, VISITOR, 1);
        clock.set(START + DURATION_MS + GRACE_MS + 1);

        assertRefused(AttemptRefused.ATTEMPT_OVER, () -> answerRight(id, VISITOR, 2));

        final Attempt stored = attemptStore.getById(id);
        assertEquals(AttemptState.FINISHED, stored.getState());
        assertEquals(Long.valueOf(START + DURATION_MS), stored.getFinishedAt());
        assertEquals(1, stored.getAnswers().size());
        assertEquals(new AttemptScore(1, 0, 39, 40), stored.getScore());
    }

    @Test
    public void answer_longAfterTheEnd_isRefused() {
        final String id = startAs(VISITOR);
        clock.advance(TimeUnit.HOURS.toMillis(3));

        assertRefused(AttemptRefused.ATTEMPT_OVER, () -> answerRight(id, VISITOR, 1));
    }

    @Test
    public void get_afterTheTime_attemptIsFinishedByItselfWithItsScore() {
        final String id = startAs(VISITOR);
        answerRight(id, VISITOR, 1);
        answerWrong(id, VISITOR, 2);
        clock.set(START + DURATION_MS + GRACE_MS + 1);

        final AttemptView view = attemptLogic.get(id, VISITOR);

        assertEquals(AttemptState.FINISHED, view.getState());
        assertEquals(Long.valueOf(START + DURATION_MS), view.getFinishedAt());
        assertEquals(0, view.getSecondsLeft());
        assertEquals(new AttemptScore(1, 1, 38, 40), view.getScore());
        assertEquals(AttemptState.FINISHED, attemptStore.getById(id).getState());
    }

    @Test
    public void get_duringTheGracePeriod_attemptIsStillInProgressWithNoSecondsLeft() {
        final String id = startAs(VISITOR);
        clock.set(START + DURATION_MS + GRACE_MS);

        final AttemptView view = attemptLogic.get(id, VISITOR);

        assertEquals(AttemptState.IN_PROGRESS, view.getState());
        assertEquals(0, view.getSecondsLeft());
        assertNull(view.getFinishedAt());
    }

    @Test
    public void get_whileInProgress_showsSecondsLeftFromTheServersClock() {
        final String id = startAs(VISITOR);
        clock.advance(45_000);

        final AttemptView view = attemptLogic.get(id, VISITOR);

        assertEquals(75, view.getSecondsLeft());
        assertEquals(START + 45_000, view.getServerNow());
        assertEquals(START + DURATION_MS, view.getExpiresAt());
    }

    /* What a player may see */

    @Test
    public void get_whileInProgress_showsTheRightOptionOnlyForAnsweredQuestions() {
        final String id = startAs(VISITOR);
        answerRight(id, VISITOR, 1);
        answerWrong(id, VISITOR, 2);

        final AttemptView view = attemptLogic.get(id, VISITOR);

        assertEquals(correctOptionId(1), question(view, 1).getCorrectOptionId());
        assertEquals(Boolean.TRUE, question(view, 1).getCorrect());
        assertEquals(correctOptionId(1), question(view, 1).getSelectedOptionId());
        assertEquals(correctOptionId(2), question(view, 2).getCorrectOptionId());
        assertEquals(Boolean.FALSE, question(view, 2).getCorrect());
        assertEquals(wrongOptionId(2), question(view, 2).getSelectedOptionId());
        for (int n = 3; n <= 40; n++) {
            assertNull(question(view, n).getCorrectOptionId());
            assertNull(question(view, n).getCorrect());
            assertNull(question(view, n).getSelectedOptionId());
        }
    }

    @Test
    public void get_afterTheEnd_reviewListsEveryQuestionButStillHidesTheAnswerOfUnansweredOnes() {
        final String id = startAs(VISITOR);
        answerWrong(id, VISITOR, 1);
        attemptLogic.finish(id, VISITOR);

        final AttemptView view = attemptLogic.get(id, VISITOR);

        assertEquals(40, view.getQuestions().size());
        assertEquals(correctOptionId(1), question(view, 1).getCorrectOptionId());
        for (int n = 2; n <= 40; n++) {
            assertNull(question(view, n).getCorrectOptionId());
        }
    }

    /* Finish */

    @Test
    public void finish_early_endsTheAttemptNowWithTheFinalScore() {
        final String id = startAs(VISITOR);
        answerRight(id, VISITOR, 1);
        clock.advance(40_000);

        final AttemptView view = attemptLogic.finish(id, VISITOR);

        assertEquals(AttemptState.FINISHED, view.getState());
        assertEquals(Long.valueOf(START + 40_000), view.getFinishedAt());
        assertEquals(0, view.getSecondsLeft());
        assertEquals(new AttemptScore(1, 0, 39, 40), view.getScore());
        assertEquals(40, view.getQuestions().size());
        assertEquals(AttemptState.FINISHED, attemptStore.getById(id).getState());
    }

    @Test
    public void finish_thenAnswer_isRefused() {
        final String id = startAs(VISITOR);
        attemptLogic.finish(id, VISITOR);

        assertRefused(AttemptRefused.ATTEMPT_OVER, () -> answerRight(id, VISITOR, 1));
        assertTrue(attemptStore.getById(id).getAnswers().isEmpty());
    }

    @Test
    public void finish_twice_keepsTheFirstEnd() {
        final String id = startAs(VISITOR);
        clock.advance(10_000);
        attemptLogic.finish(id, VISITOR);
        clock.advance(10_000);

        final AttemptView view = attemptLogic.finish(id, VISITOR);

        assertEquals(Long.valueOf(START + 10_000), view.getFinishedAt());
    }

    @Test
    public void finish_duringTheGracePeriod_endsAtTheExpiryNotLater() {
        final String id = startAs(VISITOR);
        clock.set(START + DURATION_MS + 1_000);

        assertEquals(Long.valueOf(START + DURATION_MS), attemptLogic.finish(id, VISITOR).getFinishedAt());
    }

    /* Whose attempt */

    @Test
    public void signedInUsersAttempt_answersOnlyToThatUser() {
        final String id = startAs(USER_A);

        assertNotFound(() -> attemptLogic.get(id, USER_B));
        assertNotFound(() -> attemptLogic.get(id, VISITOR));
        assertNotFound(() -> answerRight(id, USER_B, 1));
        assertNotFound(() -> answerRight(id, VISITOR, 1));
        assertNotFound(() -> attemptLogic.finish(id, USER_B));
        assertNotFound(() -> attemptLogic.finish(id, VISITOR));

        final Attempt stored = attemptStore.getById(id);
        assertEquals(AttemptState.IN_PROGRESS, stored.getState());
        assertTrue(stored.getAnswers().isEmpty());
        assertTrue(answerRight(id, USER_A, 1).isCorrect());
        assertEquals(AttemptState.FINISHED, attemptLogic.finish(id, USER_A).getState());
    }

    @Test
    public void visitorsAttempt_isReachableByItsIdWithOrWithoutSignIn() {
        final String id = startAs(VISITOR);

        assertTrue(answerRight(id, VISITOR, 1).isCorrect());
        assertTrue(answerRight(id, USER_A, 2).isCorrect());
        assertEquals(id, attemptLogic.get(id, USER_B).getId());
    }

    /* History */

    @Test
    public void listMine_returnsOnlyTheUsersAttemptsNewestFirstWithoutQuestions() {
        final String first = startAs(USER_A);
        clock.advance(1_000);
        startAs(USER_B);
        startAs(VISITOR);
        clock.advance(1_000);
        final String second = startAs(USER_A);

        final List<AttemptView> mine = attemptLogic.listMine(USER_A);

        assertEquals(Arrays.asList(second, first), mine.stream().map(AttemptView::getId).collect(Collectors.toList()));
        assertNull(mine.get(0).getQuestions());
        assertEquals(new AttemptScore(0, 0, 40, 40), mine.get(0).getScore());
    }

    @Test
    public void listMine_attemptPastItsTime_isShownAndStoredAsFinished() {
        final String old = startAs(USER_A);
        answerRight(old, USER_A, 1);
        clock.advance(DURATION_MS + GRACE_MS + 1);
        final String current = startAs(USER_A);

        final List<AttemptView> mine = attemptLogic.listMine(USER_A);

        assertEquals(current, mine.get(0).getId());
        assertEquals(AttemptState.IN_PROGRESS, mine.get(0).getState());
        assertEquals(old, mine.get(1).getId());
        assertEquals(AttemptState.FINISHED, mine.get(1).getState());
        assertEquals(Long.valueOf(START + DURATION_MS), mine.get(1).getFinishedAt());
        assertEquals(new AttemptScore(1, 0, 39, 40), mine.get(1).getScore());
        assertEquals(AttemptState.FINISHED, attemptStore.getById(old).getState());
    }

    @Test
    public void listMine_noAttempts_isEmpty() {
        startAs(USER_B);

        assertTrue(attemptLogic.listMine(USER_A).isEmpty());
    }

    /* Delete */

    @Test
    public void delete_byItsOwner_removesItFromTheHistoryAndFromReach() {
        final String kept = startAs(USER_A);
        final String removed = startAs(USER_A);

        attemptLogic.delete(removed, USER_A);

        assertEquals(Arrays.asList(kept),
            attemptLogic.listMine(USER_A).stream().map(AttemptView::getId).collect(Collectors.toList()));
        assertNotFound(() -> attemptLogic.get(removed, USER_A));
        assertEquals(EntityStatus.DELETED.toString(), attemptStore.documents.get(removed).getString("status"));
    }

    @Test
    public void delete_bySomeoneElse_isNotFoundAndTheAttemptStays() {
        final String id = startAs(USER_A);

        assertNotFound(() -> attemptLogic.delete(id, USER_B));
        assertNotFound(() -> attemptLogic.delete("WTA-no-such-attempt", USER_A));

        assertEquals(1, attemptLogic.listMine(USER_A).size());
    }

    @Test
    public void delete_visitorsAttempt_isNotFoundForEveryone() {
        final String id = startAs(VISITOR);

        assertNotFound(() -> attemptLogic.delete(id, USER_A));

        assertEquals(id, attemptLogic.get(id, VISITOR).getId());
    }

    /* Score */

    @Test
    public void score_countsCorrectWrongAndUnanswered() {
        final List<AttemptAnswer> answers = Arrays.asList(
            new AttemptAnswer("A", true, 1), new AttemptAnswer("B", false, 2), new AttemptAnswer("C", true, 3));

        assertEquals(new AttemptScore(2, 1, 37, 40), AttemptScore.of(answers, 40));
        assertEquals(new AttemptScore(0, 0, 40, 40), AttemptScore.of(new ArrayList<>(), 40));
    }

    /* The stored form */

    @Test
    public void storedForm_visitorsAttempt_carriesARemovalDate24HoursAfterItsStart() {
        final Document doc = attemptStore.documents.get(startAs(VISITOR));

        assertEquals(new Date(START + TimeUnit.HOURS.toMillis(24)), doc.get("purgeAt"));
    }

    @Test
    public void storedForm_signedInUsersAttempt_hasNoRemovalDate() {
        final Document doc = attemptStore.documents.get(startAs(USER_A));

        assertFalse(doc.containsKey("purgeAt"));
        assertEquals(USER_A, doc.getString("userId"));
    }

    @Test
    public void storedForm_readBack_isTheSameAttempt() {
        final LinkedHashMap<String, AttemptAnswer> answers = new LinkedHashMap<>();
        answers.put("Q2", new AttemptAnswer("B", true, START + 5));
        answers.put("Q1", new AttemptAnswer("D", false, START + 9));
        final Attempt attempt = Attempt.builder()
            .id("WTA-x").testId(TEST_ID).userId(null).state(AttemptState.FINISHED)
            .startedAt(START).expiresAt(START + DURATION_MS).finishedAt(START + 50L).questionCount(40)
            .answers(answers).score(new AttemptScore(1, 1, 38, 40)).build();

        final Attempt readBack = AttemptStoreMongoImpl.fromDocument(AttemptStoreMongoImpl.toDocument(attempt));

        assertEquals(attempt, readBack);
        assertEquals(Arrays.asList("Q2", "Q1"), new ArrayList<>(readBack.getAnswers().keySet()));
    }

    /** A clock the test moves by hand. */
    private static class MutableClock extends Clock {
        private volatile long millis;

        MutableClock(final long millis) {
            this.millis = millis;
        }

        void set(final long millis) {
            this.millis = millis;
        }

        void advance(final long byMillis) {
            this.millis += byMillis;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(final ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return Instant.ofEpochMilli(millis);
        }
    }

    /**
     * Keeps attempts the way Mongo does: as documents in their stored form, so a change the logic
     * does not write is lost, and a soft-deleted attempt is not returned.
     */
    private static class InMemoryAttemptStore implements AttemptStore {

        final Map<String, Document> documents = new LinkedHashMap<>();
        volatile long readDelayMillis = 0;

        private static boolean isActive(final Document doc) {
            return EntityStatus.ACTIVE.toString().equals(doc.getString("status"));
        }

        private static Attempt read(final Document doc) {
            return AttemptStoreMongoImpl.fromDocument(new Document(doc));
        }

        @Override
        public synchronized Attempt create(final Attempt attempt) {
            documents.put(attempt.getId(), AttemptStoreMongoImpl.toDocument(attempt));
            return attempt;
        }

        @Override
        public Attempt getById(final String id) {
            final Document doc;
            synchronized (this) {
                doc = documents.get(id);
            }
            if (readDelayMillis > 0) {
                try {
                    Thread.sleep(readDelayMillis);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            }
            return doc == null || !isActive(doc) ? null : read(doc);
        }

        @Override
        public synchronized Attempt update(final Attempt attempt) {
            final Document existing = documents.get(attempt.getId());
            if (existing != null && isActive(existing)) {
                documents.put(attempt.getId(), AttemptStoreMongoImpl.toDocument(attempt));
            }
            return attempt;
        }

        @Override
        public synchronized void delete(final String id) {
            final Document doc = documents.get(id);
            if (doc != null) {
                doc.put("status", EntityStatus.DELETED.toString());
            }
        }

        @Override
        public synchronized List<Attempt> listByUser(final String userId, final int limit) {
            return documents.values().stream()
                .filter(InMemoryAttemptStore::isActive)
                .filter(doc -> userId.equals(doc.getString("userId")))
                .map(InMemoryAttemptStore::read)
                .sorted((a, b) -> Long.compare(b.getStartedAt(), a.getStartedAt()))
                .limit(limit)
                .collect(Collectors.toList());
        }
    }
}
