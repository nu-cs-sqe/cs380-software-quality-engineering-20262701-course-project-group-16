package domain.model;

import java.util.List;

/** Public seat information plus hole cards only for the view owner's seat. */
public final class PlayerView {
    private final Player player;
    private final PlayerStatus status;
    private final long roundContribution;
    private final long handContribution;
    private final List<Card> holeCards;

    /** Public seat information before any private cards are revealed. */
    public PlayerView(PlayerState state) {
        this(state, List.of());
    }

    PlayerView(PlayerState state, String viewerId) {
        this(state, visibleHoleCards(state, viewerId));
    }

    private static List<Card> visibleHoleCards(PlayerState state, String viewerId) {
        String seatOwnerId = state.getPlayerId();
        if (!seatOwnerId.equals(viewerId)) {
            return List.of();
        }
        return state.getHoleCards();
    }

    private PlayerView(PlayerState state, List<Card> holeCards) {
        this.player = state.getPlayer();
        this.status = state.getStatus();
        this.roundContribution = state.getRoundContribution();
        this.handContribution = state.getHandContribution();
        this.holeCards = List.copyOf(holeCards);
    }

    public String getId() { return player.getId(); }
    public int getSeat() { return player.getSeat(); }
    public PlayerType getType() { return player.getType(); }
    public long getChipStack() { return player.getChipStack(); }
    public PlayerStatus getStatus() { return status; }
    public long getRoundContribution() { return roundContribution; }
    public long getHandContribution() { return handContribution; }
    public List<Card> getHoleCards() { return holeCards; }
}
