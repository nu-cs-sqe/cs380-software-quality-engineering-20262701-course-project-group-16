package application;

import domain.model.ActionRequest;
import java.util.Optional;

/** Owner-thread live-turn coordinator; the worker never accesses the session. */
public final class BotController implements AutoCloseable {
    private final BotSession session;
    private final BotScheduler scheduler;
    private final Runnable changed;
    private Optional<BotFailure> failure = Optional.empty();
    private Object generation = new Object();
    private boolean thinking;
    private boolean closed;
    private boolean paused;

    public BotController(BotSession session, BotScheduler scheduler, Runnable changed) {
        this.session = session;
        this.scheduler = scheduler;
        this.changed = changed;
    }

    public void advance() {
        if (closed) {
            return;
        }
        if (thinking) {
            session.invalidateBotTurns();
        }
        scheduler.cancel();
        clearStatus();
        captureNext();
    }

    /** Starts an idle turn after a table transition, preserving work and failures. */
    public void continuePlay() {
        if (!closed && !paused && !thinking && failure.isEmpty()) {
            captureNext();
        }
    }

    public void pause() {
        paused = true;
    }

    public void resume() {
        paused = false;
        continuePlay();
    }

    private void captureNext() {
        if (paused) {
            changed.run();
            return;
        }
        Optional<BotTurn> turn;
        try {
            session.refreshPrivateHandoff();
            turn = session.getBotTurn(BotComputer.DEFAULT_LIVE_EQUITY_TRIALS);
        } catch (IllegalArgumentException | IllegalStateException invalid) {
            showFailure(BotFailure.FAILED);
            return;
        }
        turn.ifPresentOrElse(this::start, changed);
    }

    private void start(BotTurn turn) {
        thinking = true;
        Object expected = generation;
        changed.run();
        try {
            scheduler.start(turn, action -> completed(expected, turn, action),
                    reason -> failed(expected, turn, reason));
        } catch (java.util.concurrent.RejectedExecutionException rejected) {
            showFailure(BotFailure.FAILED);
        }
    }

    private void completed(Object expected, BotTurn turn, ActionRequest action) {
        if (!current(expected)) {
            return;
        }
        try {
            session.applyBotDecision(turn, action);
        } catch (IllegalArgumentException | IllegalStateException
                | UnsupportedOperationException invalid) {
            showFailure(BotFailure.FAILED);
            return;
        }
        // Both acceptance and stale rejection recapture the owner's current turn.
        clearStatus();
        captureNext();
    }

    private void failed(Object expected, BotTurn turn, BotFailure reason) {
        if (!current(expected)) {
            return;
        }
        if (session.isCurrentBotTurn(turn)) {
            showFailure(reason);
        } else {
            clearStatus();
            captureNext();
        }
    }

    private boolean current(Object expected) {
        return !closed && generation == expected;
    }

    private void showFailure(BotFailure reason) {
        clearStatus();
        failure = Optional.of(reason);
        changed.run();
    }

    private void clearStatus() {
        generation = new Object();
        thinking = false;
        failure = Optional.empty();
    }

    public boolean isThinking() { return thinking; }
    public boolean isPaused() { return paused; }
    public Optional<BotFailure> getFailure() { return failure; }

    public void cancel() {
        if (!closed) {
            scheduler.cancel();
            session.invalidateBotTurns();
            clearStatus();
            changed.run();
        }
    }

    @Override
    public void close() {
        if (!closed) {
            closed = true;
            scheduler.close();
            session.invalidateBotTurns();
            clearStatus();
            changed.run();
        }
    }
}
