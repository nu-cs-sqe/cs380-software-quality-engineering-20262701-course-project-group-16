package application;

import domain.model.GameConfig;
import java.util.Map;

/** Account-table funding policy; upper limits come only from available funds and safe totals. */
public final class BuyInLimits {
    public static final long MINIMUM = 400;
    public static final long DEFAULT = 1000;

    private BuyInLimits() { }

    /** Returns the standard buy-in for a funded account. */
    public static long defaultAmount(long balance) {
        long amount = Math.min(DEFAULT, balance);
        requireAmount(amount, balance);
        return amount;
    }

    /** Checks the complete opening table, including bot stacks and room to pay winnings. */
    public static void requireOpening(Map<String, Long> choices, Map<String, Long> balances) {
        requireSelectedAccounts(choices, balances);
        choices.forEach((accountId, buyIn) -> {
            long savedBalance = balances.get(accountId);
            requireAmount(buyIn, savedBalance);
        });
        long openingChips = openingTotal(choices);
        long largestUnreservedBalance = largestUnreservedBalance(choices, balances);
        requireRoomForWinnings(openingChips, largestUnreservedBalance);
    }

    private static void requireSelectedAccounts(Map<String, Long> choices,
            Map<String, Long> balances) {
        if (!choices.keySet().equals(balances.keySet())) {
            throw new IllegalArgumentException("Choose a buy-in for each selected account only.");
        }
    }

    private static long largestUnreservedBalance(Map<String, Long> choices,
            Map<String, Long> balances) {
        return choices.entrySet().stream().mapToLong(choice -> {
            String accountId = choice.getKey();
            long savedBalance = balances.get(accountId);
            long buyIn = choice.getValue();
            return savedBalance - buyIn;
        }).max().orElse(0);
    }

    private static void requireRoomForWinnings(long openingTotal, long largestOutsideBalance) {
        long tableCeiling = FundingCapacity.ceilingForOutsideChips(largestOutsideBalance);
        if (openingTotal > tableCeiling) {
            throw new IllegalArgumentException("Funding needs room for winnings and replacements.");
        }
    }

    private static long openingTotal(Map<String, Long> choices) {
        int botSeats = GameConfig.SEAT_COUNT - choices.size();
        long total = DEFAULT * botSeats;
        for (long amount : choices.values()) {
            long remainingCapacity = Long.MAX_VALUE - total;
            if (amount > remainingCapacity) {
                throw new IllegalArgumentException("Funded table total exceeds the chip range.");
            }
            total += amount;
        }
        return total;
    }

    /** Validates a chosen buy-in against the current account balance. */
    public static void requireAmount(long amount, long balance) {
        if (amount < MINIMUM || amount > balance) {
            throw new IllegalArgumentException(
                    "Buy-in must be at least " + MINIMUM + " and fit the balance.");
        }
    }
}
