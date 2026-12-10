package application;

import bot.EquityRequest;
import bot.learning.OpponentBeliefs;
import bot.policy.BotPersonality;
import domain.model.*;
import java.util.Map;

/** Immutable worker input. Only the session constructs paired, validated snapshots. */
public final class BotTurn {
    private final Decision decision;
    private final BotCallProjection call;
    private final Map<String, OpponentBeliefs> beliefs;
    private final BotPersonality personality;

    BotTurn(Decision decision, BotCallProjection call, Map<String, OpponentBeliefs> beliefs,
            BotPersonality personality) {
        this.decision = decision;
        this.call = call;
        this.beliefs = Map.copyOf(beliefs);
        this.personality = personality;
    }

    /** Identifies the observed decision and the actions legal in that snapshot. */
    static final class Decision {
        private final String matchId;
        private final long revision;
        private final GameView view;
        private final LegalActions legal;

        Decision(String matchId, long revision, GameView view, LegalActions legal) {
            this.matchId = matchId;
            this.revision = revision;
            this.view = view;
            this.legal = legal;
        }

        boolean isCurrent(String match, long currentRevision, GameState hand) {
            boolean sameRevision = matchId.equals(match) && revision == currentRevision;
            return sameRevision && matchesHandAndActor(hand);
        }

        private boolean matchesHandAndActor(GameState hand) {
            return view.getHandId().equals(hand.getHandId())
                    && hand.getCurrentActorId().filter(view.getViewerId()::equals).isPresent();
        }
    }

    Decision decision() { return decision; }
    BotCallProjection call() { return call; }
    public String getMatchId() { return decision.matchId; }
    public long getRevision() { return decision.revision; }
    public GameView getView() { return decision.view; }
    public LegalActions getLegalActions() { return decision.legal; }
    public EquityRequest getScenario() { return call.scenario(); }
    public long getCallRefund() { return call.refund(); }
    public Map<String, OpponentBeliefs> getBeliefs() { return beliefs; }
    public BotPersonality getPersonality() { return personality; }
}
