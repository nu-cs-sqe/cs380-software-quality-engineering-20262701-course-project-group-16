package application;

import java.time.Instant;
import java.util.*;

/** One saved balance change, with the running net for its play session. */
public final class ChipHistoryEntry {
    public enum Type { HAND_SETTLEMENT, RECOVERY_REWARD }

    /** Identifies a paid hand and its cumulative contribution to the session total. */
    public static final class SettledHand {
        private final String handId;
        private final String sessionId;
        private final long sessionNet;

        public SettledHand(String handId, String sessionId, long sessionNet) {
            this.handId = handId;
            this.sessionId = sessionId;
            this.sessionNet = sessionNet;
        }
    }

    private final Instant timestamp;
    private final long change;
    private final long balance;
    private final Optional<SettledHand> hand;

    public ChipHistoryEntry(Instant timestamp, long change, long balance, SettledHand hand) {
        this(timestamp, change, balance, Optional.of(hand));
    }

    public ChipHistoryEntry(Instant timestamp, long change, long balance) {
        this(timestamp, change, balance, Optional.empty());
    }

    private ChipHistoryEntry(Instant timestamp, long change, long balance,
            Optional<SettledHand> hand) {
        this.timestamp = timestamp;
        this.change = change;
        this.balance = balance;
        this.hand = hand;
    }

    public Optional<String> getHandId() { return hand.map(settled -> settled.handId); }
    public Optional<String> getSessionId() { return hand.map(settled -> settled.sessionId); }
    public Instant getTimestamp() { return timestamp; }
    public Type getType() { return hand.isPresent() ? Type.HAND_SETTLEMENT : Type.RECOVERY_REWARD; }
    public long getChange() { return change; }
    public long getBalance() { return balance; }

    public OptionalLong getSessionNet() {
        if (hand.isEmpty()) {
            return OptionalLong.empty();
        }
        SettledHand settled = hand.orElseThrow();
        return OptionalLong.of(settled.sessionNet);
    }
}
