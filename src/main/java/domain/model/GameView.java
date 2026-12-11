package domain.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Player-specific read model; holds neither the internal GameState nor the remaining deck. */
public final class GameView {
    private final PlayerView viewer;
    private final HandContext hand;
    private final RoundState round;
    private final List<PlayerView> players;
    private final List<Card> community;
    private final long pot;

    GameView(GameState state, PlayerView owner) {
        viewer = owner;
        hand = state.handContext();
        round = state.currentRound();
        this.players = projectPlayers(state.getPlayerStates(), owner);
        this.community = state.getCommunityCards();
        this.pot = state.getPot();
    }

    private List<PlayerView> projectPlayers(List<PlayerState> seats, PlayerView owner) {
        List<PlayerView> projected = new ArrayList<>();
        for (PlayerState seat : seats) {
            String playerId = seat.getPlayerId();
            PlayerView visible = playerId.equals(owner.getId()) ? owner : new PlayerView(seat);
            projected.add(visible);
        }
        return List.copyOf(projected);
    }

    public String getViewerId() { return viewer.getId(); }
    public PlayerView getViewer() { return viewer; }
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
