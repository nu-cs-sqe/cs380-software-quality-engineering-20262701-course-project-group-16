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
        String actor = view.getViewerId();
        GameState projectedHand = afterCall(hand, actor, cost);
        PotLayout layout = PotLayout.from(projectedHand);
        refund = Math.min(cost, layout.getRefunds().get(actor));
        scenario = EquityRequest.fromView(view, equityPots(layout), trials);
    }

    EquityRequest scenario() { return scenario; }
    long refund() { return refund; }

    CallValue valueAt(double equity) {
        return new CallValue(equity, scenario.getEligiblePotAmount(), refund);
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
        for (int index = 0; index < layout.getLayers().size(); index++) {
            PotLayout.Layer layer = layout.getLayers().get(index);
            pots.add(new EquityPot("pot-" + index, layer.getAmount(), layer.getEligiblePlayers()));
        }
        return List.copyOf(pots);
    }
}
