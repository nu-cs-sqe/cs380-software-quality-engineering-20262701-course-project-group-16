package domain.model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.Predicate;

/** Stable clockwise seats. Position selection does not decide whether a betting round is over. */
public final class SeatOrder {
    private static final String DUPLICATE_SEAT_OR_ID = "Seats and player IDs must be unique.";
    private final List<PlayerState> bySeat;

    /** @throws IllegalArgumentException unless all six seats and IDs are present exactly once */
    public SeatOrder(List<PlayerState> players) {
        bySeat = indexPlayers(players);
    }

    List<PlayerState> playersBySeat() {
        return bySeat;
    }

    private List<PlayerState> indexPlayers(List<PlayerState> players) {
        if (players.size() != GameConfig.SEAT_COUNT) {
            throw new IllegalArgumentException("Six stable seat records are required.");
        }
        requireUniqueSeatsAndPlayers(players);
        List<PlayerState> indexed = new ArrayList<>(players);
        Comparator<PlayerState> physicalSeatOrder = Comparator.comparingInt(state -> {
            Player player = state.getPlayer();
            return player.getSeat();
        });
        indexed.sort(physicalSeatOrder);
        return List.copyOf(indexed);
    }

    private void requireUniqueSeatsAndPlayers(List<PlayerState> players) {
        Set<String> ids = new HashSet<>();
        Set<Integer> seats = new HashSet<>();
        for (PlayerState state : players) {
            Player player = state.getPlayer();
            int seat = player.getSeat();
            if (!seats.add(seat)) {
                throw new IllegalArgumentException(DUPLICATE_SEAT_OR_ID);
            }
            String playerId = player.getId();
            if (!ids.add(playerId)) {
                throw new IllegalArgumentException(DUPLICATE_SEAT_OR_ID);
            }
        }
    }

    /**
     * Assigns blinds among remaining players; folded/all-in seats retain their hand positions.
     * @throws IllegalArgumentException if the dealer seat is invalid or inactive for the hand
     * @throws IllegalStateException if fewer than two players remain
     */
    public HandPositions positionsFor(int dealer) {
        requireSeat(dealer);
        long remaining = bySeat.stream().filter(PlayerState::isDealtSeat).count();
        if (remaining < 2) {
            throw new IllegalStateException("A hand requires at least two remaining players.");
        }
        PlayerState button = bySeat.get(dealer);
        if (!button.isDealtSeat()) {
            throw new IllegalArgumentException("The dealer must be a remaining player.");
        }
        int smallBlind = smallBlindSeat(dealer, remaining);
        OptionalInt nextDealtSeat = nextDealerAfter(smallBlind);
        int bigBlind = nextDealtSeat.orElseThrow();
        return new HandPositions(dealer, smallBlind, bigBlind);
    }

    private int smallBlindSeat(int dealer, long remaining) {
        if (remaining == 2) {
            return dealer;
        }
        OptionalInt nextDealtSeat = nextDealerAfter(dealer);
        return nextDealtSeat.orElseThrow();
    }

    /** Moving-button policy; an empty result means no player remains. */
    public OptionalInt nextDealerAfter(int seat) {
        return nextAfter(seat, PlayerState::isDealtSeat);
    }

    /** Skips eliminated, folded and all-in players; empty means nobody can act. */
    public OptionalInt nextActorAfter(int seat) {
        return nextAfter(seat, PlayerState::canAct);
    }

    public OptionalInt firstPreflopActor(int dealer) {
        HandPositions positions = positionsFor(dealer);
        return nextActorAfter(positions.getBigBlindSeat());
    }

    public OptionalInt firstPostflopActor(int dealer) {
        positionsFor(dealer);
        return nextActorAfter(dealer);
    }

    private OptionalInt nextAfter(int seat, Predicate<PlayerState> eligible) {
        requireSeat(seat);
        for (int distance = 1; distance <= GameConfig.SEAT_COUNT; distance++) {
            int candidate = seat + distance;
            int next = candidate % GameConfig.SEAT_COUNT;
            PlayerState player = bySeat.get(next);
            if (eligible.test(player)) {
                return OptionalInt.of(next);
            }
        }
        return OptionalInt.empty();
    }

    static boolean isValidSeat(int seat) {
        return seat >= 0 && seat < GameConfig.SEAT_COUNT;
    }

    static int clockwiseOffsetAfter(int anchor, int seat) {
        int distanceFromAnchor = seat - anchor;
        int offsetFromNextSeat = distanceFromAnchor - 1;
        return Math.floorMod(offsetFromNextSeat, GameConfig.SEAT_COUNT);
    }

    private void requireSeat(int seat) {
        if (!isValidSeat(seat)) {
            throw new IllegalArgumentException("Seat must be between zero and five.");
        }
    }
}
