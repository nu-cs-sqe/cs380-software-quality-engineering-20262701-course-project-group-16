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
        this.counts = Map.copyOf(counts);
        this.completedHandIds = Set.copyOf(completedHandIds);
        requireAllCounters();
        requireNonnegativeCounts();
        requireCompletedIds();
        requireConsistentCounts();
    }

    private static Map<Statistic, Long> zeroCounts() {
        Map<Statistic, Long> counts = new EnumMap<>(Statistic.class);
        for (Statistic counter : Statistic.values()) {
            counts.put(counter, 0L);
        }
        return counts;
    }

    private void requireAllCounters() {
        if (counts.size() != Statistic.values().length) {
            throw new IllegalArgumentException("All counters are required.");
        }
    }

    private void requireNonnegativeCounts() {
        for (long count : counts.values()) {
            if (count < 0) {
                throw new IllegalArgumentException("Counters must be nonnegative.");
            }
        }
    }

    private void requireCompletedIds() {
        for (String id : completedHandIds) {
            if (id.isBlank()) {
                throw new IllegalArgumentException("Completed hand IDs must be nonblank.");
            }
        }
    }

    private void requireConsistentCounts() {
        long handsPlayed = counts.get(Statistic.HANDS);
        if (handsPlayed > completedHandIds.size()) {
            throw new IllegalArgumentException("Hands played require completed identities.");
        }
        requireSubset(Statistic.VPIP, Statistic.HANDS);
        requireSubset(Statistic.PFR, Statistic.VPIP);
        requireSubset(Statistic.THREE_BET, Statistic.PFR);
        requireSubset(Statistic.THREE_BET, Statistic.THREE_BET_OPPORTUNITY);
        requireSubset(Statistic.THREE_BET_OPPORTUNITY, Statistic.HANDS);
        requireSubset(Statistic.SAW_FLOP, Statistic.HANDS);
        requireSubset(Statistic.SHOWDOWN, Statistic.SAW_FLOP);
        requireSubset(Statistic.SHOWDOWN_PAYOUT, Statistic.SHOWDOWN);
        requireFlopCounts();
    }

    private void requireFlopCounts() {
        requireSubset(Statistic.FLOP_CBET, Statistic.FLOP_CBET_OPPORTUNITY);
        requireSubset(Statistic.FOLD_TO_CBET, Statistic.FACED_CBET);
        requireSubset(Statistic.FLOP_CBET, Statistic.POSTFLOP_BETS);
        requireSubset(Statistic.FOLD_TO_CBET, Statistic.POSTFLOP_FOLDS);
        requireDistinctCBetHands();
        requireFlopForPostflopActions();
    }

    private void requireDistinctCBetHands() {
        long openingOpportunities = counts.get(Statistic.FLOP_CBET_OPPORTUNITY);
        long flopsSeen = counts.get(Statistic.SAW_FLOP);
        long flopsFacingCBet = counts.get(Statistic.FACED_CBET);
        long flopsWithoutFacingCBet = flopsSeen - flopsFacingCBet;
        if (openingOpportunities > flopsWithoutFacingCBet) {
            throw new IllegalArgumentException("Opening and facing c-bets require distinct hands.");
        }
    }

    private void requireFlopForPostflopActions() {
        for (Statistic counter : Set.of(Statistic.POSTFLOP_BETS, Statistic.POSTFLOP_RAISES,
                Statistic.POSTFLOP_CALLS, Statistic.POSTFLOP_FOLDS)) {
            long actionCount = counts.get(counter);
            if (actionCount == 0) {
                continue;
            }
            long flopsSeen = counts.get(Statistic.SAW_FLOP);
            if (flopsSeen == 0) {
                throw new IllegalArgumentException("Postflop actions require seeing the flop.");
            }
        }
    }

    private void requireSubset(Statistic part, Statistic whole) {
        long subsetCount = counts.get(part);
        long totalCount = counts.get(whole);
        if (subsetCount > totalCount) {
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
        Map<Statistic, Long> combinedCounts = countsIncluding(hand);
        Set<String> combinedHandIds = idsIncluding(id);
        return new CompletedStatistics(combinedCounts, combinedHandIds);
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
            long previousCount = counts.get(counter);
            long handCount = hand.counts.get(counter);
            long combinedCount = Math.addExact(previousCount, handCount);

            next.put(counter, combinedCount);
        }
        return next;
    }

    private Set<String> idsIncluding(String id) {
        Set<String> ids = new HashSet<>(completedHandIds);
        ids.add(id);
        return ids;
    }
}
