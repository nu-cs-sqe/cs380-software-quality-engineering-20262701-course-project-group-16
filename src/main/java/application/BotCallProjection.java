package application;

import bot.EquityPot;
import bot.EquityRequest;
import bot.policy.CallValue;
import domain.model.*;
import java.util.ArrayList;
import java.util.List;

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
        PotLayout layout = PotLayout.from(afterCall(hand, actor, cost));
        refund = Math.min(cost, layout.getRefunds().get(actor));
        scenario = EquityRequest.fromView(view, equityPots(layout), trials);
    }

    EquityRequest scenario() { return scenario; }
    long refund() { return refund; }

    CallValue valueAt(double equity) {
        return new CallValue(equity, scenario.getEligiblePotAmount(), refund);
    }

    private GameState afterCall(GameState state, String actor, long cost) {
        return cost == 0 ? state : new BettingEngine()
                .apply(state, new ActionRequest(actor, ActionType.CALL)).getState();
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
