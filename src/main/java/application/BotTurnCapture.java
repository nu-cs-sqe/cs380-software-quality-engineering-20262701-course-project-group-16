package application;

import bot.EquityRequest;
import bot.learning.OpponentBeliefs;
import bot.policy.BotPersonality;
import domain.model.*;
import java.util.Map;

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
        String actorId = state.getCurrentActorId().orElseThrow();
        GameView view = state.viewFor(actorId);
        String matchId = table.getMatchId();
        BotTurn.Decision decision = new BotTurn.Decision(matchId, revision, view, legal);
        long callCost = legal.getCallCost();
        BotCallProjection call = new BotCallProjection(state, view, callCost, trials);

        int seat = state.getCurrentActorSeat().orElseThrow();
        Map<String, OpponentBeliefs> beliefs = table.snapshot(actorId);
        BotPersonality personality = personalityForSeat(seat);
        return new BotTurn(decision, call, beliefs, personality);
    }

    private BotPersonality personalityForSeat(int seat) {
        BotPersonality[] personalities = BotPersonality.values();
        int personalityIndex = seat % personalities.length;
        return personalities[personalityIndex];
    }
}
