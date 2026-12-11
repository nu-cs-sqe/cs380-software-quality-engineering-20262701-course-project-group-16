package application;

import domain.model.ActionRequest;
import java.util.Optional;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.*;

/** One bounded background worker; all lifecycle calls and callbacks belong to the owner. */
public final class BotWorker implements BotScheduler {
    private static final int WORKERS = 1;
    private static final int QUEUE_CAPACITY = 1;
    private static final long DEFAULT_BUDGET = TimeUnit.SECONDS.toNanos(1);
    private final BiFunction<BotTurn, BooleanSupplier, ActionRequest> computer;
    private final Dispatch dispatch;
    private final DecisionBudget budget;
    private Optional<Calculation> pending = Optional.empty();
    private volatile boolean closed;

    BotWorker(BiFunction<BotTurn, BooleanSupplier, ActionRequest> computer,
            Dispatch dispatch, DecisionBudget budget) {
        this.computer = computer;
        this.dispatch = dispatch;
        this.budget = budget;
    }

    public static BotWorker background(
            BiFunction<BotTurn, BooleanSupplier, ActionRequest> computer,
            Consumer<Runnable> owner) {
        DecisionBudget budget = new DecisionBudget(System::nanoTime, DEFAULT_BUDGET);
        return background(computer, owner, budget);
    }

    /** Desktop calculations use interruption and explicit cancellation without a deadline. */
    public static BotWorker interruptible(
            BiFunction<BotTurn, BooleanSupplier, ActionRequest> computer,
            Consumer<Runnable> owner) {
        DecisionBudget budget = new DecisionBudget();
        return background(computer, owner, budget);
    }

    private static BotWorker background(
            BiFunction<BotTurn, BooleanSupplier, ActionRequest> computer,
            Consumer<Runnable> owner, DecisionBudget budget) {
        ThreadPoolExecutor pool = new ThreadPoolExecutor(WORKERS, WORKERS, 0,
                TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(QUEUE_CAPACITY),
                BotWorker::daemonThread, new ThreadPoolExecutor.DiscardOldestPolicy());
        Dispatch dispatch = new Dispatch(pool::execute, pool::shutdownNow, owner);
        return new BotWorker(computer, dispatch, budget);
    }

    static Thread daemonThread(Runnable command) {
        Thread thread = new Thread(command, "poker-bot");
        thread.setDaemon(true);
        return thread;
    }

    @Override
    public void start(BotTurn turn, Consumer<ActionRequest> accepted, Consumer<BotFailure> failed) {
        if (closed) {
            throw new IllegalStateException("The bot worker is closed.");
        }
        cancel();
        Calculation job = new Calculation(turn, accepted, failed);
        pending = Optional.of(job);
        job.schedule();
    }

    /** Routes jobs to the worker, results to the owner, and shuts down the worker. */
    static final class Dispatch {
        private final Consumer<Runnable> execute;
        private final Runnable shutdown;
        private final Consumer<Runnable> owner;

        Dispatch(Consumer<Runnable> execute, Runnable shutdown, Consumer<Runnable> owner) {
            this.execute = execute;
            this.shutdown = shutdown;
            this.owner = owner;
        }
    }

    private final class Calculation implements Runnable {
        private final BotTurn turn;
        private final Consumer<ActionRequest> accepted;
        private final Consumer<BotFailure> failed;
        private final BooleanSupplier timedOut = budget.startTimer();
        private final AtomicBoolean cancelled = new AtomicBoolean();

        Calculation(BotTurn turn, Consumer<ActionRequest> accepted, Consumer<BotFailure> failed) {
            this.turn = turn;
            this.accepted = accepted;
            this.failed = failed;
        }

        void schedule() {
            try {
                dispatch.execute.accept(this);
            } catch (RejectedExecutionException rejected) {
                fail(BotFailure.FAILED);
            }
        }

        @Override
        public void run() {
            ActionRequest action;
            try {
                requireRunning();
                action = computer.apply(turn, this::shouldStop);
                requireRunning();
            } catch (CancellationException stopped) {
                BotFailure reason = timedOut.getAsBoolean()
                        ? BotFailure.TIMED_OUT : BotFailure.FAILED;
                fail(reason);
                return;
            } catch (RuntimeException failure) {
                fail(BotFailure.FAILED);
                return;
            }
            deliver(() -> accepted.accept(action));
        }

        private void requireRunning() {
            if (shouldStop()) {
                throw new CancellationException("This bot job is no longer current.");
            }
        }

        private boolean shouldStop() {
            if (cancelled.get()) {
                return true;
            }
            if (Thread.currentThread().isInterrupted()) {
                return true;
            }
            return timedOut.getAsBoolean();
        }

        private void fail(BotFailure reason) {
            deliver(() -> failed.accept(reason));
        }

        private void deliver(Runnable completion) {
            try {
                dispatch.owner.accept(() -> completeIfCurrent(completion));
            } catch (RejectedExecutionException stopped) {
                if (!closed) {
                    throw stopped;
                }
            }
        }

        private void completeIfCurrent(Runnable completion) {
            if (pending.filter(job -> job == this).isPresent()) {
                pending = Optional.empty();
                completion.run();
            }
        }

        void cancel() {
            cancelled.set(true);
        }
    }

    @Override
    public void cancel() {
        pending.ifPresent(Calculation::cancel);
        pending = Optional.empty();
    }

    @Override
    public void close() {
        if (!closed) {
            closed = true;
            cancel();
            dispatch.shutdown.run();
        }
    }
}
