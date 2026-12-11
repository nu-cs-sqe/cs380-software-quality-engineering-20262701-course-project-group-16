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
            long completedCount = count(counter);
            counts.put(counter, completedCount);
        }
        return new CompletedStatistics(counts, completedHandIds);
    }

    /** Restores totals and deduplication history without restoring an unfinished hand. */
    public static PlayStats fromCompleted(CompletedStatistics completed) {
        PlayStats restored = new PlayStats();
        restored.completedHandIds.addAll(completed.getCompletedHandIds());
        Map<Statistic, Long> savedCounts = completed.getCounts();
        for (Statistic counter : Statistic.values()) {
            int index = counter.ordinal();
            long completedCount = savedCounts.get(counter);
            restored.totals[index] = completedCount;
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
        int previousIndex = pendingActions.size() - 1;
        StatsAction previous = pendingActions.get(previousIndex);
        if (!followsHandOrder(previous, action)) {
            throw new IllegalArgumentException("Action contradicts the accepted hand lifecycle.");
        }
    }

    private boolean followsHandOrder(StatsAction previous, StatsAction next) {
        if (previous.getType() == ResolvedActionType.FOLD) {
            return false;
        }
        BettingStreet nextStreet = next.getStreet();
        BettingStreet previousStreet = previous.getStreet();
        return nextStreet.compareTo(previousStreet) >= 0;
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
        if (before.hasFlopCBetOpportunity() && next.hasFacedFlopCBetOpportunity()) {
            return true;
        }
        if (!before.hasFacedFlopCBetOpportunity()) {
            return false;
        }
        return next.hasFlopCBetOpportunity();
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
            long previousCount = count(counter);
            long handDelta = hand.count(counter);
            long combinedCount = Math.addExact(previousCount, handDelta);
            nextTotals[counter.ordinal()] = combinedCount;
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
        long voluntaryHands = count(Statistic.VPIP);
        long handsPlayed = getHandsPlayed();
        return percentage(voluntaryHands, handsPlayed);
    }

    /** @return 100 * preflop raise hands / hands played, or unavailable */
    public OptionalDouble getPfrPercent() {
        long raisedHands = count(Statistic.PFR);
        long handsPlayed = getHandsPlayed();
        return percentage(raisedHands, handsPlayed);
    }

    /** @return the VPIP minus PFR gap in percentage points, or unavailable */
    public OptionalDouble getVpipPfrGapPercentagePoints() {
        long voluntaryHands = count(Statistic.VPIP);
        long raisedHands = count(Statistic.PFR);
        long voluntaryHandsWithoutRaise = voluntaryHands - raisedHands;
        long handsPlayed = getHandsPlayed();
        return percentage(voluntaryHandsWithoutRaise, handsPlayed);
    }

    /** @return 100 * three-bet hands / eligible opportunity hands, or unavailable */
    public OptionalDouble getThreeBetPercent() {
        long threeBetHands = count(Statistic.THREE_BET);
        long opportunityHands = count(Statistic.THREE_BET_OPPORTUNITY);
        return percentage(threeBetHands, opportunityHands);
    }

    /** @return postflop (bets + raises) / calls; unavailable whenever calls are zero */
    public OptionalDouble getAggressionFactor() {
        long calls = count(Statistic.POSTFLOP_CALLS);
        if (calls == 0) {
            return OptionalDouble.empty();
        }
        double betsAndRaises = aggressiveActions();
        double aggressionFactor = betsAndRaises / calls;
        return OptionalDouble.of(aggressionFactor);
    }

    /** @return postflop aggression frequency as a percentage, excluding checks */
    public OptionalDouble getAggressionFrequencyPercent() {
        double aggressive = aggressiveActions();
        long calls = count(Statistic.POSTFLOP_CALLS);
        double actionsContinuingPlay = aggressive + calls;
        long folds = count(Statistic.POSTFLOP_FOLDS);
        double decisionsExcludingChecks = actionsContinuingPlay + folds;
        return percentage(aggressive, decisionsExcludingChecks);
    }

    /** @return flop c-bet hands / eligible opportunity hands, as a percentage */
    public OptionalDouble getFlopCBetPercent() {
        long cBetHands = count(Statistic.FLOP_CBET);
        long eligibleFlops = count(Statistic.FLOP_CBET_OPPORTUNITY);
        return percentage(cBetHands, eligibleFlops);
    }

    /** @return folded-to-c-bet hands / eligible faced-c-bet hands, as a percentage */
    public OptionalDouble getFoldToFlopCBetPercent() {
        long foldedFlops = count(Statistic.FOLD_TO_CBET);
        long flopsFacingCBet = count(Statistic.FACED_CBET);
        return percentage(foldedFlops, flopsFacingCBet);
    }

    /** @return showdown hands / saw-flop hands, as a percentage */
    public OptionalDouble getWtsdPercent() {
        long showdowns = count(Statistic.SHOWDOWN);
        long flopsSeen = count(Statistic.SAW_FLOP);
        return percentage(showdowns, flopsSeen);
    }

    /** @return positive contested-payout hands / showdown hands, as a percentage */
    public OptionalDouble getWonAtShowdownPercent() {
        long showdownsWithContestedPayout = count(Statistic.SHOWDOWN_PAYOUT);
        long showdowns = count(Statistic.SHOWDOWN);
        return percentage(showdownsWithContestedPayout, showdowns);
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
        if (dealtIn) {
            return;
        }
        boolean receivedChips = payout != 0 || refund != 0;
        if (participation.sawFlop() || receivedChips) {
            throw new IllegalArgumentException("A nonparticipant cannot have hand outcomes.");
        }
    }

    private void requireShowdownForPayout(HandParticipation participation, long payout) {
        if (payout > 0 && participation != HandParticipation.SHOWDOWN) {
            throw new IllegalArgumentException("A contested showdown payout requires showdown.");
        }
    }

    private void requireActionsMatchOutcome(HandParticipation participation) {
        for (StatsAction action : pendingActions) {
            requireActionMatchesOutcome(action, participation);
        }
    }

    private void requireActionMatchesOutcome(StatsAction action, HandParticipation participation) {
        BettingStreet street = action.getStreet();
        if (street != BettingStreet.PREFLOP && !participation.sawFlop()) {
            throw new IllegalArgumentException("Postflop actions require seeing the flop.");
        }
        if (action.getType() != ResolvedActionType.FOLD) {
            return;
        }
        if (continuedAfterFold(street, participation)) {
            throw new IllegalArgumentException("Folded-hand facts contradict participation.");
        }
    }

    private boolean continuedAfterFold(BettingStreet street, HandParticipation participation) {
        if (participation == HandParticipation.SHOWDOWN) {
            return true;
        }
        if (street != BettingStreet.PREFLOP) {
            return false;
        }
        return participation.sawFlop();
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
        double bets = count(Statistic.POSTFLOP_BETS);
        long raises = count(Statistic.POSTFLOP_RAISES);
        return bets + raises;
    }

    private long count(Statistic counter) {
        return totals[counter.ordinal()];
    }

    private OptionalDouble percentage(double numerator, double denominator) {
        if (denominator == 0.0) {
            return OptionalDouble.empty();
        }
        double scaledCount = 100.0 * numerator;
        double percent = scaledCount / denominator;
        return OptionalDouble.of(percent);
    }

    private String requireActiveHand() {
        return activeHandId.orElseThrow(() -> new IllegalStateException("No hand is active."));
    }
}
