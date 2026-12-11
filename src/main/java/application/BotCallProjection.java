package application;

import bot.*;
import bot.policy.CallValue;
import domain.model.*;
import java.util.*;

/** Equity inputs and the newly committed chips refunded after a hypothetical call. */
final class BotCallProjection {
    private final EquityRequest scenario;
    private final long refund;

    BotCallProjection(EquityRequest scenario, long refund) {
        this.scenario = scenario;
        this.refund = refund;
    }

    BotCallProjection(GameState hand, GameView view, long cost, int trials) {
        String actorId = view.getViewerId();
        GameState projectedHand = afterCall(hand, actorId, cost);
        PotLayout layout = PotLayout.from(projectedHand);
        long projectedRefund = layout.getRefunds().get(actorId);
        refund = Math.min(cost, projectedRefund);

        List<EquityPot> projectedPots = equityPots(layout);
        scenario = EquityRequest.fromView(view, projectedPots, trials);
    }

    EquityRequest scenario() { return scenario; }
    long refund() { return refund; }

    CallValue valueAt(double equity) {
        long eligiblePotAfterCall = scenario.getEligiblePotAmount();
        return new CallValue(equity, eligiblePotAfterCall, refund);
    }

    private GameState afterCall(GameState state, String actor, long cost) {
        if (cost == 0) {
            return state;
        }
        BettingEngine engine = new BettingEngine();
        ActionRequest call = new ActionRequest(actor, ActionType.CALL);
        BettingResult projected = engine.apply(state, call);
        return projected.getState();
    }

    private List<EquityPot> equityPots(PotLayout layout) {
        List<EquityPot> pots = new ArrayList<>();
        List<PotLayout.Layer> layers = layout.getLayers();
        for (int index = 0; index < layers.size(); index++) {
            PotLayout.Layer layer = layers.get(index);
            String potId = "pot-" + index;
            long amount = layer.getAmount();
            Set<String> eligiblePlayers = layer.getEligiblePlayers();
            EquityPot pot = new EquityPot(potId, amount, eligiblePlayers);
            pots.add(pot);
        }
        return List.copyOf(pots);
    }
}
