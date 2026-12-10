package domain.model;

/** Immutable player identity, seat, control type, and chip stack. */
public final class Player {

    private final String id;
    private final int seat;
    private final PlayerType type;
    private final long chipStack;

    /** The ID is retained verbatim. Table setup enforces uniqueness across players. */
    public Player(String id, int seat, PlayerType type, long chipStack) {
        requireIdentity(id, seat);
        requireNonnegativeStack(chipStack);
        this.id = id;
        this.seat = seat;
        this.type = type;
        this.chipStack = chipStack;
    }

    private static void requireIdentity(String id, int seat) {
        if (id.isBlank()) {
            throw new IllegalArgumentException("Player ID must not be blank.");
        }
        if (!SeatOrder.isValidSeat(seat)) {
            throw new IllegalArgumentException("Seat must be between 0 and 5.");
        }
    }

    private static void requireNonnegativeStack(long chipStack) {
        if (chipStack < 0) {
            throw new IllegalArgumentException("Chip stack must not be negative.");
        }
    }

    Player withChipStack(long chips) {
        return new Player(id, seat, type, chips);
    }

    public String getId() {
        return id;
    }

    public int getSeat() {
        return seat;
    }

    public PlayerType getType() {
        return type;
    }

    public long getChipStack() {
        return chipStack;
    }
}
