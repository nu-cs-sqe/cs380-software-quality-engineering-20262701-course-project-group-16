package domain.model;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;

/**
 * Completed-hand statistics for one player/profile, fed by an engine event thread.
 * Pending actions never affect lifetime results. Instances are not thread-safe.
 * Percentage values are unrounded; unavailable denominators use OptionalDouble.empty().
 */
public final class PlayStats {
    private final Set<String> completedHandIds = new HashSet<>();
    private final List<StatsAction> pendingActions = new ArrayList<>();
    private Optional<String> activeHandId = Optional.empty();
    private boolean dealtIn;
    private long[] totals = new long[Statistic.values().length];

    /** Creates empty statistics with no active hand. */
    public PlayStats() {
    }

    /** Independent transactional copy, including pending observations and duplicate-ID history. */
    public PlayStats copy() {
        PlayStats copy = new PlayStats();
        copy.completedHandIds.addAll(completedHandIds);
        copy.pendingActions.addAll(pendingActions);
        copy.activeHandId = activeHandId;
        copy.dealtIn = dealtIn;
        copy.totals = totals.clone();
        return copy;
    }

    /** Exports completed data only, even while observations for another hand are pending. */
    public CompletedStatistics completedSnapshot() {
        Map<Statistic, Long> counts = new EnumMap<>(Statistic.class);
        for (Statistic counter : Statistic.values()) {
            counts.put(counter, count(counter));
        }
        return new CompletedStatistics(counts, completedHandIds);
    }

    /** Restores totals and deduplication history without restoring an unfinished hand. */
    public static PlayStats fromCompleted(CompletedStatistics completed) {
        PlayStats restored = new PlayStats();
        restored.completedHandIds.addAll(completed.getCompletedHandIds());
        for (Statistic counter : Statistic.values()) {
            restored.totals[counter.ordinal()] = completed.getCounts().get(counter);
        }
        return restored;
    }

    /**
     * Begins a hand without changing lifetime totals.
     *
     * @param handId nonblank, globally unique across matches for this instance
     * @param dealtIn whether this player was actually dealt into the hand
     * @throws IllegalArgumentException if the ID is blank
     * @throws IllegalStateException if another hand is active or the ID was completed
     */
    public void beginHand(String handId, boolean dealtIn) {
        if (activeHandId.isPresent()) {
            throw new IllegalStateException("A hand is already active.");
        }
        if (handId.isBlank()) {
            throw new IllegalArgumentException("Hand ID must not be blank.");
        }
        if (completedHandIds.contains(handId)) {
            throw new IllegalStateException("This hand has already been completed.");
        }
        activeHandId = Optional.of(handId);
        this.dealtIn = dealtIn;
    }

    /**
     * Records one engine observation; rejected actions are ignored.
     *
     * @param action non-null immutable observation, delivered once per engine action
     * @throws IllegalStateException if no hand is active
     * @throws IllegalArgumentException if input contradicts participation or action order
     */
    public void recordAction(StatsAction action) {
        requireActiveHand();
        if (!action.isAccepted()) {
            return;
        }
        requireDealtParticipant();
        requireActionAfterPreviousDecision(action);
        requireConsistentCBetRole(action.getContext());
        pendingActions.add(action);
    }

    private void requireDealtParticipant() {
        if (!dealtIn) {
            throw new IllegalArgumentException(
                    "A nonparticipant cannot contribute accepted actions.");
        }
    }

    private void requireActionAfterPreviousDecision(StatsAction action) {
        if (pendingActions.isEmpty()) {
            return;
        }
        StatsAction previous = pendingActions.get(pendingActions.size() - 1);
        if (previous.getType() == ResolvedActionType.FOLD
                || action.getStreet().compareTo(previous.getStreet()) < 0) {
            throw new IllegalArgumentException("Action contradicts the accepted hand lifecycle.");
        }
    }

    private void requireConsistentCBetRole(StatsContext next) {
        for (StatsAction previous : pendingActions) {
            StatsContext before = previous.getContext();
            if (hasConflictingFlopCBetRole(before, next)) {
                throw new IllegalArgumentException(
                        "A player cannot both open and face a flop c-bet.");
            }
        }
    }

    private boolean hasConflictingFlopCBetRole(StatsContext before, StatsContext next) {
        boolean openedThenFaced =
                before.hasFlopCBetOpportunity() && next.hasFacedFlopCBetOpportunity();
        return openedThenFaced
                || (before.hasFacedFlopCBetOpportunity() && next.hasFlopCBetOpportunity());
    }

    /**
     * Atomically aggregates a completed hand. Invalid input leaves the active hand
     * and existing totals intact so the engine can supply corrected facts.
     *
     * @param handId ID of the active hand
     * @param participation furthest stage reached by this player, including an all-in runout
     * @param contestedShowdownPayout sum of payouts from contested showdown pots only
     * @param uncalledBetRefund separate refund amount, never counted as W$SD success
     * @throws IllegalStateException if no hand is active
     * @throws IllegalArgumentException if the ID or completion facts are inconsistent
     * @throws ArithmeticException if lifetime counters would overflow; nothing is committed
     */
    public void completeHand(String handId, HandParticipation participation,
            long contestedShowdownPayout, long uncalledBetRefund) {
        String activeId = requireActiveHand();
        if (!activeId.equals(handId)) {
            throw new IllegalArgumentException("Completion ID does not match the active hand.");
        }
        validateCompletion(participation, contestedShowdownPayout, uncalledBetRefund);
        HandTally hand = summarizeHand(participation, contestedShowdownPayout);
        long[] totalsAfterHand = addToLifetimeTotals(hand);
        commitCompletedHand(activeId, totalsAfterHand);
    }

    private long[] addToLifetimeTotals(HandTally hand) {
        long[] nextTotals = totals.clone();
        for (Statistic counter : Statistic.values()) {
            nextTotals[counter.ordinal()] = Math.addExact(count(counter), hand.count(counter));
        }
        return nextTotals;
    }

    private void commitCompletedHand(String handId, long[] nextTotals) {
        completedHandIds.add(handId);
        totals = nextTotals;
        activeHandId = Optional.empty();
        dealtIn = false;
        pendingActions.clear();
    }

    /** @return completed hands in which this player was dealt in */
    public long getHandsPlayed() {
        return count(Statistic.HANDS);
    }

    /** @return 100 * voluntary preflop hands / hands played, or unavailable */
    public OptionalDouble getVpipPercent() {
        return percentage(count(Statistic.VPIP), count(Statistic.HANDS));
    }

    /** @return 100 * preflop raise hands / hands played, or unavailable */
    public OptionalDouble getPfrPercent() {
        return percentage(count(Statistic.PFR), count(Statistic.HANDS));
    }

    /** @return the VPIP minus PFR gap in percentage points, or unavailable */
    public OptionalDouble getVpipPfrGapPercentagePoints() {
        return percentage(count(Statistic.VPIP) - count(Statistic.PFR), count(Statistic.HANDS));
    }

    /** @return 100 * three-bet hands / eligible opportunity hands, or unavailable */
    public OptionalDouble getThreeBetPercent() {
        return percentage(count(Statistic.THREE_BET), count(Statistic.THREE_BET_OPPORTUNITY));
    }

    /** @return postflop (bets + raises) / calls; unavailable whenever calls are zero */
    public OptionalDouble getAggressionFactor() {
        long calls = count(Statistic.POSTFLOP_CALLS);
        return calls == 0 ? OptionalDouble.empty()
                : OptionalDouble.of(aggressiveActions() / calls);
    }

    /** @return postflop aggression frequency as a percentage, excluding checks */
    public OptionalDouble getAggressionFrequencyPercent() {
        double aggressive = aggressiveActions();
        double decisions = aggressive + count(Statistic.POSTFLOP_CALLS)
                + count(Statistic.POSTFLOP_FOLDS);
        return percentage(aggressive, decisions);
    }

    /** @return flop c-bet hands / eligible opportunity hands, as a percentage */
    public OptionalDouble getFlopCBetPercent() {
        return percentage(count(Statistic.FLOP_CBET), count(Statistic.FLOP_CBET_OPPORTUNITY));
    }

    /** @return folded-to-c-bet hands / eligible faced-c-bet hands, as a percentage */
    public OptionalDouble getFoldToFlopCBetPercent() {
        return percentage(count(Statistic.FOLD_TO_CBET), count(Statistic.FACED_CBET));
    }

    /** @return showdown hands / saw-flop hands, as a percentage */
    public OptionalDouble getWtsdPercent() {
        return percentage(count(Statistic.SHOWDOWN), count(Statistic.SAW_FLOP));
    }

    /** @return positive contested-payout hands / showdown hands, as a percentage */
    public OptionalDouble getWonAtShowdownPercent() {
        return percentage(count(Statistic.SHOWDOWN_PAYOUT), count(Statistic.SHOWDOWN));
    }

    private void validateCompletion(HandParticipation participation,
            long contestedShowdownPayout, long uncalledBetRefund) {
        requireNonnegativeAwards(contestedShowdownPayout, uncalledBetRefund);
        requireParticipantOutcome(participation, contestedShowdownPayout, uncalledBetRefund);
        requireShowdownForPayout(participation, contestedShowdownPayout);
        requireActionsMatchOutcome(participation);
    }

    private void requireNonnegativeAwards(long payout, long refund) {
        if (payout < 0 || refund < 0) {
            throw new IllegalArgumentException("Payouts and refunds must not be negative.");
        }
    }

    private void requireParticipantOutcome(HandParticipation participation, long payout,
            long refund) {
        boolean receivedChips = payout != 0 || refund != 0;
        if (!dealtIn && (participation.sawFlop() || receivedChips)) {
            throw new IllegalArgumentException("A nonparticipant cannot have hand outcomes.");
        }
    }

    private void requireShowdownForPayout(HandParticipation participation, long payout) {
        if (payout > 0 && participation != HandParticipation.SHOWDOWN) {
            throw new IllegalArgumentException("A contested showdown payout requires showdown.");
        }
    }

    private void requireActionsMatchOutcome(HandParticipation participation) {
        pendingActions.forEach(action -> requireActionMatchesOutcome(action, participation));
    }

    private void requireActionMatchesOutcome(StatsAction action, HandParticipation participation) {
        boolean preflop = action.getStreet() == BettingStreet.PREFLOP;
        if (!preflop && !participation.sawFlop()) {
            throw new IllegalArgumentException("Postflop actions require seeing the flop.");
        }
        boolean playedAfterFold = participation == HandParticipation.SHOWDOWN
                || (preflop && participation.sawFlop());
        if (action.getType() == ResolvedActionType.FOLD && playedAfterFold) {
            throw new IllegalArgumentException("Folded-hand facts contradict participation.");
        }
    }

    private HandTally summarizeHand(HandParticipation participation,
            long contestedShowdownPayout) {
        HandTally tally = new HandTally();
        if (dealtIn) {
            tally.recordDealtHandOutcome(participation, contestedShowdownPayout);
            pendingActions.forEach(tally::recordAction);
        }
        return tally;
    }

    private double aggressiveActions() {
        return (double) count(Statistic.POSTFLOP_BETS) + count(Statistic.POSTFLOP_RAISES);
    }

    private long count(Statistic counter) {
        return totals[counter.ordinal()];
    }

    private OptionalDouble percentage(double numerator, double denominator) {
        return denominator == 0.0 ? OptionalDouble.empty()
                : OptionalDouble.of(100.0 * numerator / denominator);
    }

    private String requireActiveHand() {
        return activeHandId.orElseThrow(() -> new IllegalStateException("No hand is active."));
    }
}
