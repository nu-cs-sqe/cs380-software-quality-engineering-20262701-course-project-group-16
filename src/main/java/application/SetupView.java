package application;

import domain.model.*;
import java.util.*;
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
        Player viewer = players.get(viewerSeat);
        view = state.viewFor(viewer.getId(), revealed);
        currentActorSeat = state.getCurrentActorSeat().orElse(-1);
        List<Card> undealtCards = state.getRemainingDeck();
        remainingCardCount = undealtCards.size();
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
        PlayerView viewer = view.getPlayers().get(viewerSeat);
        return viewer.getHoleCards();
    }
    public String getHandId() { return view.getHandId(); }
    public GamePhase getPhase() { return view.getPhase(); }
    public List<Card> getCommunityCards() { return view.getCommunityCards(); }
    public List<PlayerStatus> getStatuses() {
        List<PlayerView> seats = view.getPlayers();
        return seats.stream().map(PlayerView::getStatus).collect(Collectors.toUnmodifiableList());
    }
    public long getRoundContribution(int seat) {
        PlayerView seated = view.getPlayers().get(seat);
        return seated.getRoundContribution();
    }
    public long getHandContribution(int seat) {
        PlayerView seated = view.getPlayers().get(seat);
        return seated.getHandContribution();
    }
    public long getCurrentBet() { return view.getCurrentBet(); }
}
