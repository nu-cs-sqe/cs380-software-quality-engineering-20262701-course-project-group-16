package application;

import bot.*;
import bot.policy.*;
import domain.model.ActionRequest;
import domain.model.ActionType;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.CancellationException;
import java.util.function.*;

/** Calculates one bot action on a worker from the captured turn. */
public final class BotComputer {
    public static final int DEFAULT_LIVE_EQUITY_TRIALS = 512;
    private final BiFunction<EquityRequest, BooleanSupplier, EquityEstimate> estimate;
    private final DoubleSupplier random;

    public BotComputer() {
        this(new MonteCarloEquityEstimator()::estimate, new Random()::nextDouble);
    }

    BotComputer(BiFunction<EquityRequest, BooleanSupplier, EquityEstimate> estimate,
            DoubleSupplier random) {
        this.estimate = estimate;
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
        EquityEstimate equity = estimate.apply(turn.getScenario(), cancelled);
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
}
