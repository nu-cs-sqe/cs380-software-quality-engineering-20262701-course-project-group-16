package domain.model;

/** Requests use betting meaning; all-in is an amount outcome, not an action type. */
public enum ActionType {
    FOLD(ResolvedActionType.FOLD),
    CHECK(ResolvedActionType.CHECK),
    CALL(ResolvedActionType.CALL),
    BET(ResolvedActionType.BET),
    RAISE(ResolvedActionType.RAISE);

    private final ResolvedActionType resolvedType;

    ActionType(ResolvedActionType resolvedType) {
        this.resolvedType = resolvedType;
    }

    ResolvedActionType resolvedType() {
        return resolvedType;
    }
}
