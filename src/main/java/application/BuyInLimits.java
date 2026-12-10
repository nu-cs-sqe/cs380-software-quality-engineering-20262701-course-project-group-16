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
        if (!choices.keySet().equals(balances.keySet())) {
            throw new IllegalArgumentException("Choose a buy-in for each selected account only.");
        }
        choices.forEach((id, amount) -> requireAmount(amount, balances.get(id)));
        long largestUnreservedBalance = choices.entrySet().stream()
                .mapToLong(choice -> balances.get(choice.getKey()) - choice.getValue())
                .max().orElse(0);
        long openingTableTotal = openingTotal(choices);
        long safeTableCeiling =
                FundingCapacity.ceilingForOutsideChips(largestUnreservedBalance);
        if (openingTableTotal > safeTableCeiling) {
            throw new IllegalArgumentException("Funding needs room for winnings and replacements.");
        }
    }

    private static long openingTotal(Map<String, Long> choices) {
        long total = DEFAULT * (GameConfig.SEAT_COUNT - choices.size());
        for (long amount : choices.values()) {
            if (amount > Long.MAX_VALUE - total) {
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
