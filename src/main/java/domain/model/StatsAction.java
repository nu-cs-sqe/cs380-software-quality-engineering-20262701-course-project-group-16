package domain.model;

/** One resolved action with its engine outcome and statistical opportunities. */
public final class StatsAction {
    public enum Outcome { ACCEPTED, REJECTED }

    private final Outcome outcome;
    private final ResolvedAction action;
    private final StatsContext context;

    /** Both outcomes require valid observations. Only accepted observations update statistics. */
    public StatsAction(Outcome outcome, ResolvedAction action, StatsContext context) {
        this.outcome = outcome;
        this.action = action;
        this.context = context;
        validateContext();
    }

    boolean isPreflopRaise() {
        if (action.street() != BettingStreet.PREFLOP) {
            return false;
        }
        return action.type() == ResolvedActionType.RAISE;
    }

    boolean isAccepted() { return outcome == Outcome.ACCEPTED; }
    BettingStreet getStreet() { return action.street(); }
    ResolvedActionType getType() { return action.type(); }
    long getChipsAdded() { return action.chipsAdded(); }
    StatsContext getContext() { return context; }

    private void validateContext() {
        requireMatchingRaiseClassification();
        requireEligibleThreeBetDecision();
        requireFlopOpportunityStreet();
        requireCBetOpeningDecision();
        requireCBetResponseDecision();
    }

    private void requireMatchingRaiseClassification() {
        boolean hasRaiseClassification = context.getPreflopRaiseType() != PreflopRaiseType.NONE;
        if (isPreflopRaise() != hasRaiseClassification) {
            throw new IllegalArgumentException("Preflop raise context must match the action.");
        }
    }

    private void requireEligibleThreeBetDecision() {
        if (!context.hasThreeBetOpportunity()) {
            return;
        }
        if (!isPreflopWagerResponse()) {
            throw new IllegalArgumentException("Invalid three-bet opportunity context.");
        }
    }

    private boolean isPreflopWagerResponse() {
        if (action.street() != BettingStreet.PREFLOP) {
            return false;
        }
        return action.isResponseToWager();
    }

    private void requireFlopOpportunityStreet() {
        boolean hasFlopCBetRole = context.hasFlopCBetOpportunity()
                || context.hasFacedFlopCBetOpportunity();
        if (hasFlopCBetRole && action.street() != BettingStreet.FLOP) {
            throw new IllegalArgumentException("Flop opportunity context belongs to the flop.");
        }
    }

    private void requireCBetOpeningDecision() {
        if (context.hasFlopCBetOpportunity() && !action.isOpeningDecision()) {
            throw new IllegalArgumentException("A c-bet opportunity requires an opening decision.");
        }
    }

    private void requireCBetResponseDecision() {
        if (context.hasFacedFlopCBetOpportunity() && !action.isResponseToWager()) {
            throw new IllegalArgumentException("Facing a c-bet requires a response decision.");
        }
    }
}
