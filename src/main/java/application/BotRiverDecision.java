package application;

import bot.*;
import domain.model.*;
import domain.model.RiverOutcomeEvaluator.Outcome;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Uses provable river outcomes and collectible chips to choose a legal passive action. */
final class BotRiverDecision {
    private final BotTurn turn;

    BotRiverDecision(BotTurn turn) {
        this.turn = turn;
    }

    Optional<ActionType> exactAction(BooleanSupplier cancelled) {
        GameView view = turn.getView();
        if (view.getPhase() != GamePhase.RIVER) {
            return Optional.empty();
        }
        EquityRequest cards = turn.getScenario();
        RiverOutcomeEvaluator evaluator = new RiverOutcomeEvaluator();
        Outcome outcome = evaluator.evaluate(cards.getBoard(), cards.getHoleCards(), cancelled);
        if (outcome == Outcome.UNCERTAIN) {
            return Optional.empty();
        }
        return Optional.of(actionForKnownOutcome(outcome));
    }

    ActionType actionForKnownOutcome(Outcome outcome) {
        LegalActions legal = turn.getLegalActions();
        if (legal.getActions().contains(ActionType.CHECK)) {
            return ActionType.CHECK;
        }
        if (outcome != Outcome.GUARANTEED_LOSS) {
            return ActionType.CALL;
        }
        return coversCallRisk() ? ActionType.CALL : ActionType.FOLD;
    }

    /** Even a losing holding can recover a refund or a pot with no opposing claimant. */
    private boolean coversCallRisk() {
        EquityRequest scenario = turn.getScenario();
        long solePayout = uncontestedPayout(scenario);
        LegalActions legal = turn.getLegalActions();
        long callCost = legal.getCallCost();
        long refund = turn.getCallRefund();
        long callRisk = callCost - refund;
        return solePayout >= callRisk;
    }

    private long uncontestedPayout(EquityRequest scenario) {
        long payout = 0;
        String actorId = scenario.getHeroId();
        for (EquityPot pot : scenario.getPots()) {
            Set<String> eligible = pot.getEligiblePlayers();
            if (eligible.size() == 1 && eligible.contains(actorId)) {
                payout += pot.getAmount();
            }
        }
        return payout;
    }
}
