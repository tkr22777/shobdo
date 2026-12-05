package modules;

import akka.actor.ActorSystem;
import com.google.inject.AbstractModule;
import com.google.inject.Inject;
import play.Configuration;
import common.stores.MongoStoreFactory;
import play.inject.ApplicationLifecycle;
import scala.concurrent.ExecutionContext;
import scala.concurrent.duration.Duration;
import utilities.Constants;
import utilities.ShobdoLogger;
import word.WordLogic;
import word.caches.WordCache;
import word.stores.WordStoreMongoImpl;
import wordtest.TestLogic;
import wordtest.stores.TestStoreMongoImpl;

import javax.inject.Singleton;
import java.time.Clock;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * This module handles scheduled/periodic tasks in the application.
 * It uses Akka's scheduler to run tasks at specified intervals.
 */
public class SchedulerModule extends AbstractModule {

    private static final ShobdoLogger log = new ShobdoLogger(SchedulerModule.class);

    @Override
    protected void configure() {
        bind(TaskScheduler.class).asEagerSingleton();
    }

    /**
     * Singleton class that manages the periodic task.
     */
    @Singleton
    public static class TaskScheduler {

        private final ActorSystem actorSystem;
        private final ExecutionContext executionContext;
        private volatile Thread startupThread;

        @Inject
        public TaskScheduler(ActorSystem actorSystem,
                            ExecutionContext executionContext,
                            ApplicationLifecycle lifecycle,
                            Configuration config) {
            this.actorSystem = actorSystem;
            this.executionContext = executionContext;

            // Register stop hook first so it always fires
            lifecycle.addStopHook(() -> {
                log.debug("Shutting down scheduled tasks");
                final Thread startup = startupThread;
                if (startup != null) {
                    startup.interrupt();
                }
                return CompletableFuture.completedFuture(null);
            });

            // Skip all scheduling when disabled (e.g. during tests)
            if (!config.getBoolean("shobdo.scheduler.enabled", true)) {
                log.debug("SchedulerModule disabled via shobdo.scheduler.enabled=false — skipping all tasks");
                return;
            }

            final WordLogic wordLogic = new WordLogic(
                new WordStoreMongoImpl(
                    MongoStoreFactory.getWordCollection()
                ),
                WordCache.getCache()
            );

            // Startup work, off the request threads: one low-priority thread does the tasks one after
            // the other, so they never run in parallel. Until it is done the pool is empty and
            // searches are answered from the database.
            startupThread = startupThread(() -> {
                wordLogic.fillRandomWordPool();
                wordLogic.warmSearchCache();
                topUpTestBank();
            });
            startupThread.start();

            // Periodic refresh every 2 hours
            actorSystem.scheduler().schedule(
                Duration.create(2, TimeUnit.HOURS),
                Duration.create(2, TimeUnit.HOURS),
                () -> wordLogic.fillRandomWordPool(),
                executionContext
            );
        }

        /** Word test: makes sure stored tests exist, so the game works without an admin step. */
        private static void topUpTestBank() {
            try {
                new TestLogic(
                    new TestStoreMongoImpl(MongoStoreFactory.getWordTestsCollection()),
                    new WordStoreMongoImpl(MongoStoreFactory.getWordCollection()),
                    Clock.systemUTC(),
                    new Random()
                ).ensureBank(Constants.TEST_BANK_TARGET);
            } catch (Exception e) {
                log.error("@SM001 Failed to top up the test bank: " + e.getMessage());
            }
        }

        private static Thread startupThread(final Runnable tasks) {
            final Thread thread = new Thread(tasks, "shobdo-startup");
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY);
            return thread;
        }
    }
} 