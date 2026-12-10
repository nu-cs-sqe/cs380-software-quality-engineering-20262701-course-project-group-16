package domain.model;

/** The street, resolved betting action and chips newly committed by that action. */
public final class ResolvedAction {
    private final BettingStreet street;
    private final ResolvedActionType type;
    private final long chipsAdded;

    public ResolvedAction(BettingStreet street, ResolvedActionType type, long chipsAdded) {
        this.street = street;
        this.type = type;
        this.chipsAdded = chipsAdded;
        validateChipAmount();
        validateStreet();
    }

    private void validateChipAmount() {
        if (chipsAdded < 0) {
            throw new IllegalArgumentException(
                "Action fields must be present and chips nonnegative.");
        }

        if (requiresChips() != (chipsAdded > 0)) {
            throw new IllegalArgumentException("Chip amount does not match the resolved action.");
        }
    }

    private boolean requiresChips() {
        return type != ResolvedActionType.CHECK && type != ResolvedActionType.FOLD;
    }

    private void validateStreet() {
        if (street == BettingStreet.PREFLOP && type == ResolvedActionType.BET) {
            throw new IllegalArgumentException(
                "A preflop opening raise must be resolved as RAISE.");
        }

        if (street != BettingStreet.PREFLOP && type == ResolvedActionType.FORCED_POST) {
            throw new IllegalArgumentException("Forced posts belong to preflop.");
        }
    }

    boolean isResponseToWager() {
        return type == ResolvedActionType.CALL || type == ResolvedActionType.FOLD
                || type == ResolvedActionType.RAISE;
    }

    boolean isOpeningDecision() {
        return type == ResolvedActionType.BET || type == ResolvedActionType.CHECK
                || type == ResolvedActionType.FOLD;
    }

    BettingStreet street() { return street; }
    ResolvedActionType type() { return type; }
    long chipsAdded() { return chipsAdded; }
}
