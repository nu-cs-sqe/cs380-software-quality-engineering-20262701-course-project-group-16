package domain.model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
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
        if (!hasValidPositions()) {
            throw new IllegalArgumentException("Invalid six-seat hand positions.");
        }
    }

    private boolean hasValidPositions() {
        if (!SeatOrder.isValidSeat(dealerSeat)) {
            return false;
        }
        if (!SeatOrder.isValidSeat(smallBlindSeat)) {
            return false;
        }
        if (!SeatOrder.isValidSeat(bigBlindSeat)) {
            return false;
        }
        return bigBlindSeat != smallBlindSeat && bigBlindSeat != dealerSeat;
    }

    /** Last active seat in street order; a lone player has no response-position advantage. */
    public boolean isInPosition(int seat, Set<Integer> activeSeats, boolean preflop) {
        requireDecisionSeats(seat, activeSeats);
        if (activeSeats.size() < 2) {
            return false;
        }
        int anchorSeat = preflop ? bigBlindSeat : dealerSeat;
        int lastActiveSeat = lastActiveSeatAfter(anchorSeat, activeSeats);
        return lastActiveSeat == seat;
    }

    private int lastActiveSeatAfter(int anchorSeat, Set<Integer> activeSeats) {
        Comparator<Integer> clockwise = Comparator.comparingInt(
                seat -> SeatOrder.clockwiseOffsetAfter(anchorSeat, seat));
        Optional<Integer> last = activeSeats.stream().max(clockwise);
        return last.orElseThrow();
    }

    private void requireDecisionSeats(int seat, Set<Integer> activeSeats) {
        if (!SeatOrder.isValidSeat(seat) || hasSeatOutsideTable(activeSeats)) {
            throw new IllegalArgumentException("Decision seats must belong to the table.");
        }
    }

    private boolean hasSeatOutsideTable(Set<Integer> seats) {
        for (int seat : seats) {
            if (!SeatOrder.isValidSeat(seat)) {
                return true;
            }
        }
        return false;
    }

    /** Posts the two opening blinds and returns the players in physical seat order. */
    public List<PlayerState> postBlinds(SeatOrder seats, GameConfig config) {
        List<PlayerState> players = new ArrayList<>(seats.playersBySeat());
        long smallBlind = config.getSmallBlind();
        postBlind(players, smallBlindSeat, smallBlind);
        long bigBlind = config.getBigBlind();
        postBlind(players, bigBlindSeat, bigBlind);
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
