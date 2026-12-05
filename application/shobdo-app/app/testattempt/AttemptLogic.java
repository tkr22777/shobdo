package testattempt;

import com.google.common.util.concurrent.Striped;
import exceptions.AttemptRefused;
import exceptions.EntityDoesNotExist;
import testattempt.objects.AnswerResult;
import testattempt.objects.Attempt;
import testattempt.objects.AttemptAnswer;
import testattempt.objects.AttemptScore;
import testattempt.objects.AttemptState;
import testattempt.objects.AttemptView;
import testattempt.stores.AttemptStore;
import utilities.Constants;
import utilities.ShobdoLogger;
import wordtest.TestLogic;
import wordtest.objects.StoredTest;
import wordtest.objects.TestOption;
import wordtest.objects.TestQuestion;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Lock;
import java.util.function.Supplier;

/**
 * Attempts: a player taking a stored test against the clock. The server's clock decides
 * everything about time; the client's clock is never trusted.
 */
public class AttemptLogic {

    private static final ShobdoLogger log = new ShobdoLogger(AttemptLogic.class);
    /** One change at a time per attempt, so two requests can never both answer a question. */
    private static final Striped<Lock> LOCKS = Striped.lock(64);

    private final AttemptStore attemptStore;
    private final TestLogic testLogic;
    private final Clock clock;

    public AttemptLogic(final AttemptStore attemptStore, final TestLogic testLogic, final Clock clock) {
        this.attemptStore = attemptStore;
        this.testLogic = testLogic;
        this.clock = clock;
    }

    /** Starts an attempt on a random stored test. `userId` is null for a visitor. */
    public AttemptView start(final String userId) {
        final StoredTest test = testLogic.getRandomTest();
        final long now = clock.millis();
        final LinkedHashMap<String, AttemptAnswer> noAnswers = new LinkedHashMap<>();
        final Attempt attempt = Attempt.builder()
            .id(String.format("%s-%s", Constants.PREFIX_TEST_ATTEMPT_ID, UUID.randomUUID()))
            .testId(test.getId())
            .userId(userId == null || userId.trim().isEmpty() ? null : userId)
            .state(AttemptState.IN_PROGRESS)
            .startedAt(now)
            .expiresAt(now + TimeUnit.SECONDS.toMillis(Constants.TEST_DURATION_SECONDS))
            .questionCount(test.getQuestions().size())
            .answers(noAnswers)
            .score(AttemptScore.of(noAnswers.values(), test.getQuestions().size()))
            .build();
        attemptStore.create(attempt);
        log.debug("start attempt id:" + attempt.getId() + " test:" + test.getId());
        return AttemptView.full(attempt, test, now);
    }

    /** Records the one answer to a question and says whether it was right. */
    public AnswerResult answer(final String attemptId, final String userId,
                               final String questionId, final String optionId) {
        return locked(attemptId, () -> {
            final long now = clock.millis();
            final Attempt attempt = settled(load(attemptId, userId), now);
            if (attempt.getState() == AttemptState.FINISHED) {
                throw new AttemptRefused(AttemptRefused.ATTEMPT_OVER, "The attempt is over");
            }
            final TestQuestion question = question(testLogic.getTestOfAttempt(attempt.getTestId()), questionId);
            if (!hasOption(question, optionId)) {
                throw new IllegalArgumentException("Unknown optionId: " + optionId);
            }
            if (attempt.getAnswers().containsKey(questionId)) {
                throw new AttemptRefused(AttemptRefused.ALREADY_ANSWERED, "The question is already answered");
            }
            final boolean correct = question.getCorrectOptionId().equals(optionId);
            attempt.getAnswers().put(questionId, new AttemptAnswer(optionId, correct, now));
            attempt.setScore(AttemptScore.of(attempt.getAnswers().values(), attempt.getQuestionCount()));
            attemptStore.update(attempt);
            return new AnswerResult(questionId, optionId, correct, question.getCorrectOptionId(),
                attempt.getScore(), AttemptView.secondsLeft(attempt, now), now);
        });
    }

    /** Ends the attempt now. Ending an attempt that is already over changes nothing. */
    public AttemptView finish(final String attemptId, final String userId) {
        return locked(attemptId, () -> {
            final long now = clock.millis();
            final Attempt attempt = settled(load(attemptId, userId), now);
            if (attempt.getState() == AttemptState.IN_PROGRESS) {
                finishAt(attempt, Math.min(now, attempt.getExpiresAt()));
            }
            return AttemptView.full(attempt, testLogic.getTestOfAttempt(attempt.getTestId()), now);
        });
    }

    /** The attempt as its player may see it now. */
    public AttemptView get(final String attemptId, final String userId) {
        return locked(attemptId, () -> {
            final long now = clock.millis();
            final Attempt attempt = settled(load(attemptId, userId), now);
            return AttemptView.full(attempt, testLogic.getTestOfAttempt(attempt.getTestId()), now);
        });
    }

    /** The signed-in user's previous attempts, newest first, each in its true state. */
    public List<AttemptView> listMine(final String userId) {
        final long now = clock.millis();
        final List<AttemptView> views = new ArrayList<>();
        for (final Attempt listed : attemptStore.listByUser(userId, Constants.TEST_ATTEMPT_HISTORY_LIMIT)) {
            Attempt attempt = listed;
            if (isOutOfTime(listed, now)) {
                // read again under the lock: the listed copy may be stale by now
                attempt = locked(listed.getId(), () -> {
                    final Attempt current = attemptStore.getById(listed.getId());
                    return current == null ? null : settled(current, now);
                });
            }
            if (attempt != null) {
                views.add(AttemptView.summary(attempt, now));
            }
        }
        return views;
    }

    /** Removes an attempt from its owner's history. A visitor's attempt has no owner. */
    public void delete(final String attemptId, final String userId) {
        locked(attemptId, () -> {
            final Attempt attempt = attemptStore.getById(attemptId);
            if (attempt == null || attempt.getUserId() == null || !attempt.getUserId().equals(userId)) {
                throw new EntityDoesNotExist(Constants.Messages.EntityNotFound(attemptId));
            }
            attemptStore.delete(attemptId);
            return null;
        });
    }

    /**
     * A signed-in user's attempt answers only to that user; a visitor's attempt answers to whoever
     * holds its id. Anyone else is told it does not exist.
     */
    private Attempt load(final String attemptId, final String userId) {
        final Attempt attempt = attemptStore.getById(attemptId);
        if (attempt == null || !mayAccess(attempt, userId)) {
            throw new EntityDoesNotExist(Constants.Messages.EntityNotFound(attemptId));
        }
        return attempt;
    }

    static boolean mayAccess(final Attempt attempt, final String userId) {
        return attempt.getUserId() == null || attempt.getUserId().equals(userId);
    }

    /** True when an attempt still marked in progress can no longer be answered. */
    static boolean isOutOfTime(final Attempt attempt, final long now) {
        return attempt.getState() == AttemptState.IN_PROGRESS
            && now > attempt.getExpiresAt() + Constants.TEST_ANSWER_GRACE_MS;
    }

    /** Finishes the attempt if its time has passed; it ended when its time ended, not now. */
    private Attempt settled(final Attempt attempt, final long now) {
        if (isOutOfTime(attempt, now)) {
            finishAt(attempt, attempt.getExpiresAt());
        }
        return attempt;
    }

    private void finishAt(final Attempt attempt, final long finishedAt) {
        attempt.setState(AttemptState.FINISHED);
        attempt.setFinishedAt(finishedAt);
        attemptStore.update(attempt);
    }

    private static TestQuestion question(final StoredTest test, final String questionId) {
        for (final TestQuestion question : test.getQuestions()) {
            if (question.getId().equals(questionId)) {
                return question;
            }
        }
        throw new IllegalArgumentException("Unknown questionId: " + questionId);
    }

    private static boolean hasOption(final TestQuestion question, final String optionId) {
        for (final TestOption option : question.getOptions()) {
            if (option.getId().equals(optionId)) {
                return true;
            }
        }
        return false;
    }

    private static <T> T locked(final String attemptId, final Supplier<T> action) {
        final Lock lock = LOCKS.get(attemptId);
        lock.lock();
        try {
            return action.get();
        } finally {
            lock.unlock();
        }
    }
}
