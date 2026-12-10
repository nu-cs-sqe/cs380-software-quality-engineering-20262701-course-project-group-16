package application;

import bot.EquityPot;
import bot.EquityRequest;
import domain.model.ActionType;
import domain.model.GamePhase;
import domain.model.RiverOutcomeEvaluator;
import domain.model.RiverOutcomeEvaluator.Outcome;
import java.util.Optional;
import java.util.function.BooleanSupplier;

/** Uses provable river outcomes and collectible chips to choose a legal passive action. */
final class BotRiverDecision {
    private BotRiverDecision() { }

    static Optional<ActionType> exactAction(BotTurn turn, BooleanSupplier cancelled) {
        if (turn.getView().getPhase() != GamePhase.RIVER) {
            return Optional.empty();
        }
        EquityRequest cards = turn.getScenario();
        Outcome outcome = new RiverOutcomeEvaluator().evaluate(cards.getBoard(),
                cards.getHoleCards(), cancelled);
        if (outcome == Outcome.UNCERTAIN) {
            return Optional.empty();
        }
        return Optional.of(actionForKnownOutcome(turn, outcome));
    }

    static ActionType actionForKnownOutcome(BotTurn turn, Outcome outcome) {
        if (turn.getLegalActions().getActions().contains(ActionType.CHECK)) {
            return ActionType.CHECK;
        }
        return outcome == Outcome.GUARANTEED_LOSS && !coversCallRisk(turn)
                ? ActionType.FOLD : ActionType.CALL;
    }

    /** Even a losing holding can recover a refund or a pot with no opposing claimant. */
    private static boolean coversCallRisk(BotTurn turn) {
        EquityRequest scenario = turn.getScenario();
        long solePayout = scenario.getPots().stream()
                .filter(pot -> pot.getEligiblePlayers().size() == 1
                        && pot.getEligiblePlayers().contains(scenario.getHeroId()))
                .mapToLong(EquityPot::getAmount).sum();
        long risk = turn.getLegalActions().getCallCost() - turn.getCallRefund();
        return solePayout >= risk;
    }
}
