package application;

import domain.model.ActionRequest;
import java.util.Optional;
import java.util.concurrent.RejectedExecutionException;

/** Owner-thread live-turn coordinator; the worker never accesses the session. */
public final class BotController implements AutoCloseable {
    private final BotSession session;
    private final BotScheduler scheduler;
    private final Runnable onBotStateChanged;
    private final Runnable onBotActionAccepted;
    private Optional<BotFailure> failure = Optional.empty();
    private Optional<Object> activeTurnToken = Optional.empty();
    private boolean closed;
    private boolean paused;

    public BotController(BotSession session, BotScheduler scheduler, Runnable onBotStateChanged,
            Runnable onBotActionAccepted) {
        this.session = session;
        this.scheduler = scheduler;
        this.onBotStateChanged = onBotStateChanged;
        this.onBotActionAccepted = onBotActionAccepted;
    }

    public void advance() {
        if (closed) {
            return;
        }
        if (isThinking()) {
            session.invalidateBotTurns();
        }
        scheduler.cancel();
        clearStatus();
        captureNext();
    }

    /** Starts an idle turn after a table transition, preserving work and failures. */
    public void continuePlay() {
        if (closed || paused) {
            return;
        }
        if (isThinking() || failure.isPresent()) {
            return;
        }
        captureNext();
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
            onBotStateChanged.run();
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
        turn.ifPresentOrElse(this::start, onBotStateChanged);
    }

    private void start(BotTurn turn) {
        Object expected = new Object();
        activeTurnToken = Optional.of(expected);
        onBotStateChanged.run();
        try {
            scheduler.start(turn, action -> completed(expected, turn, action),
                    reason -> failed(expected, turn, reason));
        } catch (RejectedExecutionException rejected) {
            showFailure(BotFailure.FAILED);
        }
    }

    private void completed(Object expected, BotTurn turn, ActionRequest action) {
        if (!current(expected)) {
            return;
        }
        boolean accepted;
        try {
            accepted = session.applyBotDecision(turn, action);
        } catch (IllegalArgumentException | IllegalStateException
                | UnsupportedOperationException invalid) {
            showFailure(BotFailure.FAILED);
            return;
        }
        clearStatus();
        if (accepted) {
            onBotActionAccepted.run();
        }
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
        if (closed) {
            return false;
        }
        return activeTurnToken.filter(token -> token == expected).isPresent();
    }

    private void showFailure(BotFailure reason) {
        clearStatus();
        failure = Optional.of(reason);
        onBotStateChanged.run();
    }

    private void clearStatus() {
        activeTurnToken = Optional.empty();
        failure = Optional.empty();
    }

    public boolean isThinking() { return activeTurnToken.isPresent(); }
    public boolean isPaused() { return paused; }
    public Optional<BotFailure> getFailure() { return failure; }

    public void cancel() {
        if (!closed) {
            scheduler.cancel();
            session.invalidateBotTurns();
            clearStatus();
            onBotStateChanged.run();
        }
    }

    @Override
    public void close() {
        if (!closed) {
            closed = true;
            scheduler.close();
            session.invalidateBotTurns();
            clearStatus();
            onBotStateChanged.run();
        }
    }
}
