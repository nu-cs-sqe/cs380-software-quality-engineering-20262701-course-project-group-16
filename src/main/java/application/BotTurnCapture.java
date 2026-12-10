package application;

import bot.EquityPot;
import bot.EquityRequest;
import bot.policy.BotPersonality;
import domain.model.ActionRequest;
import domain.model.ActionType;
import domain.model.BettingEngine;
import domain.model.GameState;
import domain.model.GameView;
import domain.model.LegalActions;
import domain.model.PotLayout;
import java.util.ArrayList;
import java.util.List;

/** Projects the acting bot's view and hypothetical call into immutable worker input. */
final class BotTurnCapture {
    private BotTurnCapture() { }

    static void requireTrials(int trials) {
        if (trials < 1 || trials > EquityRequest.MAX_SIMULATIONS) {
            throw new IllegalArgumentException("Use a bounded positive simulation count.");
        }
    }

    static BotTurn capture(GameState state, LegalActions legal, long revision, int trials,
            BotTable table) {
        String actor = state.getCurrentActorId().orElseThrow();
        GameView view = state.viewFor(actor);
        PotLayout layout = PotLayout.from(afterCall(state, actor, legal.getCallCost()));
        long newRefund = Math.min(legal.getCallCost(), layout.getRefunds().get(actor));
        EquityRequest scenario = EquityRequest.fromView(view, equityPots(layout), trials);
        int seat = state.getCurrentActorSeat().orElseThrow();
        return new BotTurn(table.getMatchId(), revision, view, legal, scenario, newRefund,
                table.snapshot(actor), personalityForSeat(seat));
    }

    private static BotPersonality personalityForSeat(int seat) {
        BotPersonality[] personalities = BotPersonality.values();
        return personalities[seat % personalities.length];
    }

    private static GameState afterCall(GameState state, String actor, long cost) {
        return cost == 0 ? state : new BettingEngine()
                .apply(state, new ActionRequest(actor, ActionType.CALL)).getState();
    }

    private static List<EquityPot> equityPots(PotLayout layout) {
        List<EquityPot> pots = new ArrayList<>();
        for (int index = 0; index < layout.getLayers().size(); index++) {
            PotLayout.Layer layer = layout.getLayers().get(index);
            pots.add(new EquityPot("pot-" + index, layer.getAmount(), layer.getEligiblePlayers()));
        }
        return List.copyOf(pots);
    }
}
