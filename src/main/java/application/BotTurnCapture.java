package application;

import bot.EquityRequest;
import bot.policy.BotPersonality;
import domain.model.GameState;
import domain.model.GameView;
import domain.model.LegalActions;

/** Projects the acting bot's view and hypothetical call into immutable worker input. */
final class BotTurnCapture {
    private final BotTable table;
    private final long revision;

    BotTurnCapture(BotTable table, long revision) {
        this.table = table;
        this.revision = revision;
    }

    static void requireTrials(int trials) {
        if (trials < 1 || trials > EquityRequest.MAX_SIMULATIONS) {
            throw new IllegalArgumentException("Use a bounded positive simulation count.");
        }
    }

    BotTurn capture(GameState state, LegalActions legal, int trials) {
        String actor = state.getCurrentActorId().orElseThrow();
        GameView view = state.viewFor(actor);
        BotTurn.Decision decision = new BotTurn.Decision(table.getMatchId(), revision, view, legal);
        BotCallProjection call = new BotCallProjection(state, view, legal.getCallCost(), trials);
        int seat = state.getCurrentActorSeat().orElseThrow();
        return new BotTurn(decision, call, table.snapshot(actor), personalityForSeat(seat));
    }

    private BotPersonality personalityForSeat(int seat) {
        BotPersonality[] personalities = BotPersonality.values();
        return personalities[seat % personalities.length];
    }
}
