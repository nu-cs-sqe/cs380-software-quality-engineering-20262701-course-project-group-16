package domain.model;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** Player-specific read model; holds neither the internal GameState nor the remaining deck. */
public final class GameView {
    private final String viewerId;
    private final HandContext hand;
    private final RoundState round;
    private final List<PlayerView> players;
    private final List<Card> community;
    private final long pot;

    GameView(GameState state, PlayerView owner) {
        viewerId = owner.getId();
        hand = state.handContext();
        round = state.currentRound();
        this.players = state.getPlayerStates().stream()
                .map(seat -> seat.getPlayerId().equals(viewerId) ? owner : new PlayerView(seat))
                .collect(Collectors.toUnmodifiableList());
        this.community = state.getCommunityCards();
        this.pot = state.getPot();
    }

    public String getViewerId() { return viewerId; }
    public GameConfig getConfig() { return hand.config(); }
    public String getHandId() { return hand.handId(); }
    public GamePhase getPhase() { return round.phase(); }
    public HandPositions getPositions() { return hand.positions(); }
    public Optional<String> getCurrentActorId() { return round.actor(); }
    public List<PlayerView> getPlayers() { return players; }
    public List<Card> getCommunityCards() { return community; }
    public long getPot() { return pot; }
    public long getCurrentBet() { return round.betting().getCurrentBet(); }
    public long getLastFullRaiseSize() { return round.betting().getLastFullRaiseSize(); }
    public Set<String> getPlayersToAct() { return round.betting().getPlayersToAct(); }
    public Set<String> getPlayersAllowedToRaise() {
        return round.betting().getPlayersAllowedToRaise();
    }
}
