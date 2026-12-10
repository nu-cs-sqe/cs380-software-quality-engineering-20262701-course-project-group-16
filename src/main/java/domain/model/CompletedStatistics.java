package domain.model;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Immutable completed counters and duplicate-prevention IDs; no pending-hand data. */
public final class CompletedStatistics {
    private final Map<Statistic, Long> counts;
    private final Set<String> completedHandIds;

    public CompletedStatistics() {
        this(zeroCounts(), Set.of());
    }

    public CompletedStatistics(Map<Statistic, Long> counts, Set<String> completedHandIds) {
        requireAllCounters(counts);
        requireNonnegativeCounts(counts);
        requireCompletedIds(completedHandIds);
        requireConsistentCounts(counts, completedHandIds.size());
        this.counts = Map.copyOf(counts);
        this.completedHandIds = Set.copyOf(completedHandIds);
    }

    private static Map<Statistic, Long> zeroCounts() {
        Map<Statistic, Long> counts = new EnumMap<>(Statistic.class);
        for (Statistic counter : Statistic.values()) {
            counts.put(counter, 0L);
        }
        return counts;
    }

    private static void requireAllCounters(Map<Statistic, Long> counts) {
        if (counts.size() != Statistic.values().length) {
            throw new IllegalArgumentException("All counters are required.");
        }
    }

    private static void requireNonnegativeCounts(Map<Statistic, Long> counts) {
        for (long count : counts.values()) {
            if (count < 0) {
                throw new IllegalArgumentException("Counters must be nonnegative.");
            }
        }
    }

    private static void requireCompletedIds(Set<String> ids) {
        for (String id : ids) {
            if (id.isBlank()) {
                throw new IllegalArgumentException("Completed hand IDs must be nonblank.");
            }
        }
    }

    private static void requireConsistentCounts(Map<Statistic, Long> counts, int completed) {
        if (counts.get(Statistic.HANDS) > completed) {
            throw new IllegalArgumentException("Hands played require completed identities.");
        }
        requireSubset(counts, Statistic.VPIP, Statistic.HANDS);
        requireSubset(counts, Statistic.PFR, Statistic.VPIP);
        requireSubset(counts, Statistic.THREE_BET, Statistic.PFR);
        requireSubset(counts, Statistic.THREE_BET, Statistic.THREE_BET_OPPORTUNITY);
        requireSubset(counts, Statistic.THREE_BET_OPPORTUNITY, Statistic.HANDS);
        requireSubset(counts, Statistic.SAW_FLOP, Statistic.HANDS);
        requireSubset(counts, Statistic.SHOWDOWN, Statistic.SAW_FLOP);
        requireSubset(counts, Statistic.SHOWDOWN_PAYOUT, Statistic.SHOWDOWN);
        requireFlopCounts(counts);
    }

    private static void requireFlopCounts(Map<Statistic, Long> counts) {
        requireSubset(counts, Statistic.FLOP_CBET, Statistic.FLOP_CBET_OPPORTUNITY);
        requireSubset(counts, Statistic.FOLD_TO_CBET, Statistic.FACED_CBET);
        requireSubset(counts, Statistic.FLOP_CBET, Statistic.POSTFLOP_BETS);
        requireSubset(counts, Statistic.FOLD_TO_CBET, Statistic.POSTFLOP_FOLDS);
        requireDistinctCBetHands(counts);
        requireFlopForPostflopActions(counts);
    }

    private static void requireDistinctCBetHands(Map<Statistic, Long> counts) {
        if (counts.get(Statistic.FLOP_CBET_OPPORTUNITY)
                > counts.get(Statistic.SAW_FLOP) - counts.get(Statistic.FACED_CBET)) {
            throw new IllegalArgumentException("Opening and facing c-bets require distinct hands.");
        }
    }

    private static void requireFlopForPostflopActions(Map<Statistic, Long> counts) {
        for (Statistic counter : Set.of(Statistic.POSTFLOP_BETS, Statistic.POSTFLOP_RAISES,
                Statistic.POSTFLOP_CALLS, Statistic.POSTFLOP_FOLDS)) {
            if (counts.get(counter) > 0 && counts.get(Statistic.SAW_FLOP) == 0) {
                throw new IllegalArgumentException("Postflop actions require seeing the flop.");
            }
        }
    }

    private static void requireSubset(Map<Statistic, Long> counts, Statistic part,
            Statistic whole) {
        if (counts.get(part) > counts.get(whole)) {
            throw new IllegalArgumentException(part + " cannot exceed " + whole + ".");
        }
    }

    public Map<Statistic, Long> getCounts() { return counts; }
    public Set<String> getCompletedHandIds() { return completedHandIds; }

    /** Adds one authoritative completed hand; repeated delivery has no effect. */
    public CompletedStatistics addHand(CompletedStatistics hand) {
        String id = hand.singleCompletedHandId();
        if (completedHandIds.contains(id)) {
            return this;
        }
        return new CompletedStatistics(countsIncluding(hand), idsIncluding(id));
    }

    private String singleCompletedHandId() {
        if (completedHandIds.size() != 1) {
            throw new IllegalArgumentException("Supply exactly one completed hand.");
        }
        return completedHandIds.iterator().next();
    }

    private Map<Statistic, Long> countsIncluding(CompletedStatistics hand) {
        Map<Statistic, Long> next = new EnumMap<>(Statistic.class);
        for (Statistic counter : Statistic.values()) {
            next.put(counter, Math.addExact(counts.get(counter), hand.counts.get(counter)));
        }
        return next;
    }

    private Set<String> idsIncluding(String id) {
        Set<String> ids = new HashSet<>(completedHandIds);
        ids.add(id);
        return ids;
    }
}
