package domain.model;

/**
 * Immutable accepted engine result, with resolved all-in meaning and explicit stats context.
 * Construct only after engine legality checks; construction validates structural consistency.
 */
public final class AcceptedAction {
    private final String handId;
    private final String playerId;
    private final long roundContributionAfter;
    private final boolean becameAllIn;
    private final StatsAction observation;

    /** The round total includes the chips added by this observation. */
    public AcceptedAction(String handId, String playerId, StatsAction observation,
            long roundContributionAfter, boolean becameAllIn) {
        this.handId = handId;
        this.playerId = playerId;
        this.observation = observation;
        this.roundContributionAfter = roundContributionAfter;
        this.becameAllIn = becameAllIn;
        requireIdentity();
        requireContributionResult();
    }

    private void requireIdentity() {
        if (handId.isBlank() || playerId.isBlank()) {
            throw new IllegalArgumentException("Hand and player IDs are required.");
        }
    }

    private void requireContributionResult() {
        if (!observation.isAccepted()) {
            throw new IllegalArgumentException("Cannot apply a rejected observation.");
        }
        long addedChips = observation.getChipsAdded();
        if (roundContributionAfter < addedChips) {
            throw new IllegalArgumentException("Round contribution must include the added chips.");
        }
        if (becameAllIn && addedChips == 0) {
            throw new IllegalArgumentException("Going all-in requires committing chips.");
        }
    }

    boolean isWager() {
        ResolvedActionType type = getType();
        return type == ResolvedActionType.BET || type == ResolvedActionType.RAISE;
    }

    public boolean isRiverWager() {
        return getStreet() == BettingStreet.RIVER && isWager();
    }

    public boolean isPreflopFold() {
        return getStreet() == BettingStreet.PREFLOP && getType() == ResolvedActionType.FOLD;
    }

    boolean isPreflopRaise() {
        return observation.isPreflopRaise();
    }

    boolean isFlopContinuationBet() {
        if (getStreet() != BettingStreet.FLOP) {
            return false;
        }
        if (getType() != ResolvedActionType.BET) {
            return false;
        }
        StatsContext context = getStatsContext();
        return context.hasFlopCBetOpportunity();
    }

    public String getHandId() { return handId; }
    public String getPlayerId() { return playerId; }
    public BettingStreet getStreet() { return observation.getStreet(); }
    public ResolvedActionType getType() { return observation.getType(); }
    public long getChipsAdded() { return observation.getChipsAdded(); }
    public long getRoundContributionAfter() { return roundContributionAfter; }
    public boolean becameAllIn() { return becameAllIn; }
    public StatsContext getStatsContext() { return observation.getContext(); }
    public StatsAction toStatsAction() { return observation; }
}
