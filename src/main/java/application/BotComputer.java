package application;

import bot.*;
import bot.policy.*;
import domain.model.*;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.function.*;

/** Calculates one bot action on a worker from the captured turn. */
public final class BotComputer {
    public static final int DEFAULT_LIVE_EQUITY_TRIALS = 512;
    private final EquityCalculation estimator;
    private final DoubleSupplier random;

    public BotComputer() {
        this(new MonteCarloEquityEstimator()::estimate, new Random()::nextDouble);
    }

    BotComputer(EquityCalculation estimator, DoubleSupplier random) {
        this.estimator = estimator;
        this.random = random;
    }

    public ActionRequest decide(BotTurn turn, BooleanSupplier cancelled) {
        requireRunning(cancelled);
        Optional<ActionType> exact = new BotRiverDecision(turn).exactAction(cancelled);
        requireRunning(cancelled);
        return exact.map(type -> new ActionRequest(turn.getScenario().getHeroId(), type))
                .orElseGet(() -> sampledAction(turn, cancelled));
    }

    private ActionRequest sampledAction(BotTurn turn, BooleanSupplier cancelled) {
        EquityEstimate equity = estimator.estimate(turn.getScenario(), cancelled);
        requireRunning(cancelled);
        CallValue call = turn.call().valueAt(equity.getEquity());
        PolicyRequest request = new PolicyRequest(turn.getView(), turn.getLegalActions(),
                call, turn.getBeliefs());
        return new BotPolicy().distribution(request, turn.getPersonality())
                .sample(random.getAsDouble());
    }

    private void requireRunning(BooleanSupplier cancelled) {
        if (cancelled.getAsBoolean()) {
            throw new CancellationException("The bot calculation was cancelled.");
        }
    }

    @FunctionalInterface
    interface EquityCalculation {
        EquityEstimate estimate(EquityRequest request, BooleanSupplier cancelled);
    }
}
