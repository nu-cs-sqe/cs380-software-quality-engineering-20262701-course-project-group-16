package domain.model;

import java.util.Optional;
import java.util.OptionalLong;

/** Immutable engine provenance, with explicit aggression absence and exact raise counts. */
public final class BettingHistory {
    private final Optional<String> finalPreflopAggressorId;
    private final long flopCBetAmount;
    private final long preflopRaiseCount;

    /** Creates an unraised hand with no recorded flop continuation bet. */
    public BettingHistory() {
        this(Optional.empty(), 0);
    }

    /** Creates history for a known preflop aggressor. */
    public BettingHistory(String aggressor, long flopCBetAmount) {
        this(Optional.of(aggressor), flopCBetAmount);
    }

    /** Creates history for a known aggressor and exact accepted raise count. */
    public BettingHistory(String aggressor, long flopCBetAmount, long preflopRaiseCount) {
        this(Optional.of(aggressor), flopCBetAmount, preflopRaiseCount);
    }

    public BettingHistory(Optional<String> aggressor, long flopCBetAmount) {
        this(aggressor, flopCBetAmount, aggressor.isPresent() ? 1 : 0);
    }

    public BettingHistory(Optional<String> aggressor, long flopCBetAmount,
            long preflopRaiseCount) {
        finalPreflopAggressorId = aggressor;
        this.flopCBetAmount = flopCBetAmount;
        this.preflopRaiseCount = preflopRaiseCount;
        validateAggression();
    }

    private void validateAggression() {
        boolean hasAggressor = finalPreflopAggressorId.isPresent();
        boolean blankId = finalPreflopAggressorId.filter(String::isBlank).isPresent();
        boolean unraisedCBet = flopCBetAmount > 0 && !hasAggressor;
        if (blankId || flopCBetAmount < 0 || unraisedCBet) {
            throw new IllegalArgumentException(
                    "A c-bet needs an aggressor; IDs and amounts must be valid.");
        }
        boolean hasRaises = preflopRaiseCount > 0;
        if (preflopRaiseCount < 0 || hasRaises != hasAggressor) {
            throw new IllegalArgumentException("A positive raise count requires an aggressor.");
        }
    }

    public long getPreflopRaiseCount() { return preflopRaiseCount; }

    PreflopRaiseType nextRaiseType() {
        if (preflopRaiseCount == 0) {
            return PreflopRaiseType.OPENING_RAISE;
        }
        if (preflopRaiseCount == 1) {
            return PreflopRaiseType.THREE_BET;
        }
        return preflopRaiseCount == 2 ? PreflopRaiseType.FOUR_BET : PreflopRaiseType.LATER_RAISE;
    }

    BettingHistory after(AcceptedAction action) {
        if (action.isPreflopRaise()) {
            long nextRaiseCount = Math.addExact(preflopRaiseCount, 1);
            return new BettingHistory(action.getPlayerId(), 0, nextRaiseCount);
        }
        if (action.isFlopContinuationBet()) {
            long cBetTarget = action.getRoundContributionAfter();
            return new BettingHistory(finalPreflopAggressorId, cBetTarget, preflopRaiseCount);
        }
        return this;
    }

    public Optional<String> getFinalPreflopAggressorId() { return finalPreflopAggressorId; }

    public OptionalLong getFlopCBetAmount() {
        return flopCBetAmount == 0 ? OptionalLong.empty() : OptionalLong.of(flopCBetAmount);
    }
}
