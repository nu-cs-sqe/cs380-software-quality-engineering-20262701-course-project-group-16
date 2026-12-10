package application;

import domain.model.*;
import java.util.List;
import java.util.stream.Collectors;

/** Immutable display snapshot with public players and only explicitly revealed human cards. */
public final class SetupView {
    private final GameView view;
    private final List<Player> players;
    private final int currentActorSeat;
    private final int viewerSeat;
    private final int remainingCardCount;

    SetupView(GameState state, int viewerSeat, boolean revealed) {
        players = List.copyOf(state.getPlayers());
        this.viewerSeat = viewerSeat;
        view = state.viewFor(players.get(viewerSeat).getId(), revealed);
        currentActorSeat = state.getCurrentActorSeat().orElse(-1);
        remainingCardCount = state.getRemainingDeck().size();
    }

    public List<Player> getPlayers() { return players; }
    public HandPositions getPositions() { return view.getPositions(); }
    /** Current actor's stable seat, or -1 when there is no pending decision. */
    public int getCurrentActorSeat() { return currentActorSeat; }
    public int getViewerSeat() { return viewerSeat; }
    public long getSmallBlind() { return view.getConfig().getSmallBlind(); }
    public long getBigBlind() { return view.getConfig().getBigBlind(); }
    public long getPot() { return view.getPot(); }
    public int getRemainingCardCount() { return remainingCardCount; }
    public List<Card> getHoleCards() {
        return view.getPlayers().get(viewerSeat).getHoleCards();
    }
    public String getHandId() { return view.getHandId(); }
    public GamePhase getPhase() { return view.getPhase(); }
    public List<Card> getCommunityCards() { return view.getCommunityCards(); }
    public List<PlayerStatus> getStatuses() {
        return view.getPlayers().stream().map(PlayerView::getStatus)
                .collect(Collectors.toUnmodifiableList());
    }
    public long getRoundContribution(int seat) {
        return view.getPlayers().get(seat).getRoundContribution();
    }
    public long getHandContribution(int seat) {
        return view.getPlayers().get(seat).getHandContribution();
    }
    public long getCurrentBet() { return view.getCurrentBet(); }
}
