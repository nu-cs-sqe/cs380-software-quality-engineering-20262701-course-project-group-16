package domain.model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/** Immutable positions for one hand. In heads-up play the dealer is also the small blind. */
public final class HandPositions {
    private final int dealerSeat;
    private final int smallBlindSeat;
    private final int bigBlindSeat;

    /** @throws IllegalArgumentException for out-of-range or incompatible positions */
    public HandPositions(int dealer, int smallBlind, int bigBlind) {
        this.dealerSeat = dealer;
        this.smallBlindSeat = smallBlind;
        this.bigBlindSeat = bigBlind;
        requirePositions();
    }

    private void requirePositions() {
        boolean validSeats = SeatOrder.isValidSeat(dealerSeat)
                && SeatOrder.isValidSeat(smallBlindSeat) && SeatOrder.isValidSeat(bigBlindSeat);
        boolean distinctBigBlind = bigBlindSeat != smallBlindSeat && bigBlindSeat != dealerSeat;
        if (!validSeats || !distinctBigBlind) {
            throw new IllegalArgumentException("Invalid six-seat hand positions.");
        }
    }

    /** Last active seat in street order; a lone player has no response-position advantage. */
    public boolean isInPosition(int seat, Set<Integer> activeSeats, boolean preflop) {
        requireDecisionSeats(seat, activeSeats);
        if (activeSeats.size() < 2) {
            return false;
        }
        int anchor = preflop ? bigBlindSeat : dealerSeat;
        int lastActiveSeat = activeSeats.stream().max(Comparator.comparingInt(
                actor -> SeatOrder.clockwiseOffsetAfter(anchor, actor))).orElseThrow();
        return lastActiveSeat == seat;
    }

    private void requireDecisionSeats(int seat, Set<Integer> activeSeats) {
        if (!SeatOrder.isValidSeat(seat)
                || activeSeats.stream().anyMatch(actor -> !SeatOrder.isValidSeat(actor))) {
            throw new IllegalArgumentException("Decision seats must belong to the table.");
        }
    }

    /** Posts the two opening blinds and returns the players in physical seat order. */
    public List<PlayerState> postBlinds(SeatOrder seats, GameConfig config) {
        List<PlayerState> players = new ArrayList<>(seats.playersBySeat());
        postBlind(players, smallBlindSeat, config.getSmallBlind());
        postBlind(players, bigBlindSeat, config.getBigBlind());
        return List.copyOf(players);
    }

    private void postBlind(List<PlayerState> players, int seat, long blind) {
        PlayerState beforeBlind = players.get(seat);
        PlayerState afterBlind = beforeBlind.postingBlind(blind);
        players.set(seat, afterBlind);
    }

    public int getDealerSeat() { return dealerSeat; }
    public int getSmallBlindSeat() { return smallBlindSeat; }
    public int getBigBlindSeat() { return bigBlindSeat; }
}
