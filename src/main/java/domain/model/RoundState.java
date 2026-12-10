package domain.model;

import java.util.Optional;
import java.util.Set;

/** Phase, next actor and outstanding betting decisions at one point in a hand. */
public final class RoundState {
    private final GamePhase phase;
    private final Optional<String> actor;
    private final BettingProgress betting;

    public RoundState(GamePhase phase, Optional<String> actor, BettingProgress betting) {
        this.phase = phase;
        this.actor = actor;
        this.betting = betting;
        validateCurrentActor();
        requireClosedTerminalBetting();
    }

    private void validateCurrentActor() {
        Set<String> pending = betting.getPlayersToAct();
        boolean actorMatchesPending = actor.map(pending::contains)
                .orElse(pending.isEmpty());
        if (!actorMatchesPending) {
            throw new IllegalArgumentException(
                    "The current actor must be a pending active player.");
        }
    }

    private void requireClosedTerminalBetting() {
        boolean terminal = phase == GamePhase.SHOWDOWN || phase == GamePhase.COMPLETION;
        if (terminal && betting.hasOpenDecisions()) {
            throw new IllegalArgumentException("A terminal phase has no betting decisions.");
        }
    }

    GamePhase phase() { return phase; }

    Optional<String> actor() { return actor; }

    BettingProgress betting() { return betting; }
}
