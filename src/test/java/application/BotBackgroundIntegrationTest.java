package application;

import bot.MonteCarloEquityEstimator;
import bot.UniformDealSampler;
import domain.model.PokerHandEvaluator;
import domain.model.ActionRequest;
import domain.model.ActionType;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

@Tag("integration")
class BotBackgroundIntegrationTest {
    private final AtomicReference<Thread> ownerThread = new AtomicReference<>();
    private final ExecutorService ownerExecutor = Executors.newSingleThreadExecutor(command -> {
        Thread thread = new Thread(command, "bot-test-owner");
        ownerThread.set(thread);
        return thread;
    });

    @AfterEach
    void stopOwner() {
        ownerExecutor.shutdownNow();
    }

    private void onOwner(Runnable command)
            throws InterruptedException, ExecutionException, TimeoutException {
        ownerExecutor.submit(command).get(5, TimeUnit.SECONDS);
    }

    private boolean isOwner() {
        return Thread.currentThread() == ownerThread.get();
    }

    @Test
    void bg01ComputesOffTheOwnerThreadAndDispatchesBackToIt()
            throws InterruptedException, ExecutionException, TimeoutException {
        BotTurn turn = BotFixtures.started(1).getBotTurn(64).orElseThrow();
        CountDownLatch done = new CountDownLatch(1);
        AtomicBoolean background = new AtomicBoolean();
        AtomicBoolean owner = new AtomicBoolean();
        List<ActionRequest> actions = new ArrayList<>();
        List<BotFailure> errors = new ArrayList<>();
        BotWorker worker = BotWorker.interruptible((input, stop) -> {
            background.set(!isOwner());
            return new BotComputer().decide(input, stop);
        }, ownerExecutor::execute);
        try {
            onOwner(() -> worker.start(turn, action -> {
                owner.set(isOwner());
                actions.add(action);
                done.countDown();
            }, reason -> {
                errors.add(reason);
                done.countDown();
            }));
            assertTrue(done.await(5, TimeUnit.SECONDS));
            assertTrue(background.get());
            assertTrue(owner.get());
            assertTrue(errors.isEmpty(), errors::toString);
            assertEquals(1, actions.size());
            assertTrue(turn.getLegalActions().getActions().contains(actions.get(0).getType()));
        } finally {
            onOwner(worker::close);
        }
    }

    @Test
    void bg02ReplacementKeepsOnlyTheNewestQueuedJob()
            throws InterruptedException, ExecutionException, TimeoutException {
        BotTurn turn = BotFixtures.started(1).getBotTurn(1).orElseThrow();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(1);
        AtomicInteger calculations = new AtomicInteger();
        AtomicInteger accepted = new AtomicInteger();
        List<BotFailure> errors = new ArrayList<>();
        BotWorker worker = BotWorker.background((input, stop) -> {
            if (calculations.incrementAndGet() == 1) {
                entered.countDown();
                try {
                    assertTrue(release.await(5, TimeUnit.SECONDS), "Release blocked worker");
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
            return new ActionRequest(input.getView().getViewerId(), ActionType.CALL);
        }, ownerExecutor::execute);
        try {
            Runnable start = () -> worker.start(turn, action -> {
                accepted.incrementAndGet();
                done.countDown();
            }, reason -> {
                errors.add(reason);
                done.countDown();
            });
            onOwner(start);
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            onOwner(() -> {
                start.run();
                start.run();
            });
            release.countDown();
            assertTrue(done.await(5, TimeUnit.SECONDS));
            assertTrue(errors.isEmpty(), errors::toString);
            assertEquals(2, calculations.get());
            assertEquals(1, accepted.get());
        } finally {
            release.countDown();
            onOwner(worker::close);
        }
    }

    @Test
    void bg03RealAdaptiveTurnsReachAHumanWithoutBlockingTheOwner()
            throws InterruptedException, ExecutionException, TimeoutException {
        AtomicReference<CountDownLatch> done = new AtomicReference<>(new CountDownLatch(1));
        List<SetupSession> sessions = new ArrayList<>();
        List<BotController> controllers = new ArrayList<>();
        AtomicBoolean owner = new AtomicBoolean(true);
        long started = System.nanoTime();
        onOwner(() -> {
            SetupSession session = BotFixtures.started(1);
            sessions.add(session);
            BotWorker worker = BotWorker.background(seededComputer()::decide,
                    ownerExecutor::execute);
            Runnable observeStatus = () -> {
                owner.compareAndSet(true, isOwner());
                BotController current = controllers.get(0);
                if (current.getFailure().isPresent()) {
                    done.get().countDown();
                } else if (!current.isThinking() && session.getBotTurn(1).isEmpty()) {
                    done.get().countDown();
                }
            };
            Runnable observeAcceptance = () -> owner.compareAndSet(true, isOwner());
            BotController controller = new BotController(session, worker, observeStatus,
                    observeAcceptance);
            controllers.add(controller);
            controller.advance();
        });
        try {
            awaitHuman(done, controllers.get(0));
            assertTrue(owner.get());
            onOwner(() -> {
                SetupSession session = sessions.get(0);
                assertEquals(0, session.getView().orElseThrow().getCurrentActorSeat());
                assertEquals(3, session.getAcceptedActions().size());
                assertTrue(session.getView().orElseThrow().getHoleCards().isEmpty());
                long chips = session.getView().orElseThrow().getPot()
                        + session.getView().orElseThrow().getPlayers().stream()
                        .mapToLong(player -> player.getChipStack()).sum();
                assertEquals(6000, chips);
            });
            System.out.printf(java.util.Locale.ROOT,
                    "E06 live bot-to-human flow: %.3f ms%n",
                    (System.nanoTime() - started) / 1_000_000.0);
        } finally {
            onOwner(() -> controllers.get(0).close());
        }
    }
    private static BotComputer seededComputer() {
        Random deals = new Random(380);
        MonteCarloEquityEstimator estimator = new MonteCarloEquityEstimator(
                new PokerHandEvaluator(), new UniformDealSampler(deals::nextInt));
        return new BotComputer(estimator::estimate, new Random(16)::nextDouble);
    }

    // The test drives explicit user retries; production never retries automatically.
    private void awaitHuman(AtomicReference<CountDownLatch> done, BotController controller)
            throws InterruptedException, ExecutionException, TimeoutException {
        int maximumRetries = 2;
        for (int retries = 0; retries <= maximumRetries; retries++) {
            assertTrue(done.get().await(5, TimeUnit.SECONDS), "Owner callback did not arrive");
            Optional<BotFailure> failure = readFailure(controller);
            if (failure.isEmpty()) {
                return;
            }
            assertEquals(Optional.of(BotFailure.TIMED_OUT), failure);
            assertTrue(retries < maximumRetries, "All explicitly retried jobs timed out");
            done.set(new CountDownLatch(1));
            onOwner(controller::advance);
        }
    }

    private Optional<BotFailure> readFailure(BotController controller)
            throws InterruptedException, ExecutionException, TimeoutException {
        AtomicReference<Optional<BotFailure>> failure = new AtomicReference<>(Optional.empty());
        onOwner(() -> failure.set(controller.getFailure()));
        return failure.get();
    }

}
