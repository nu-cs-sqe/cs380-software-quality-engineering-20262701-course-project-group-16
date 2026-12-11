package domain.model;

import java.util.EnumSet;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;

/** Immutable options for the current actor. Amounts are in chips. */
public final class LegalActions {
    private static final LegalActions NONE = new LegalActions(Set.of(), 0, Optional.empty());
    private final Set<ActionType> actions;
    private final long callCost;
    private final Optional<Wager> wager;

    private LegalActions(Set<ActionType> actions, long callCost, Optional<Wager> wager) {
        this.actions = Set.copyOf(actions);
        this.callCost = callCost;
        this.wager = wager;
    }

    public static LegalActions none() { return NONE; }

    static LegalActions forDecision(long callCost, Optional<Wager> wager) {
        ActionType response = callCost == 0 ? ActionType.CHECK : ActionType.CALL;
        Set<ActionType> actions = EnumSet.of(ActionType.FOLD, response);
        if (wager.isPresent()) {
            Wager limits = wager.orElseThrow();
            ActionType wagerType = limits.getType();
            actions.add(wagerType);
        }
        return new LegalActions(actions, callCost, wager);
    }

    public Set<ActionType> getActions() { return actions; }
    /** Actual capped chip deduction, or zero when a call is unavailable. */
    public long getCallCost() { return callCost; }
    public Optional<Wager> getWager() { return wager; }

    /** Legal total contribution targets for either BET or RAISE. */
    public static final class Wager {
        private final ActionType type;
        private final long maximumTarget;
        private final OptionalLong minimumFullTarget;
        private final OptionalLong shortAllInTarget;

        Wager(ActionType type, long currentTarget, long requiredIncrease, long maximumTarget) {
            this.type = type;
            this.maximumTarget = maximumTarget;
            minimumFullTarget = fullTarget(currentTarget, requiredIncrease);
            long availableIncrease = maximumTarget - currentTarget;
            boolean onlyShortAllInAvailable = availableIncrease < requiredIncrease;
            shortAllInTarget = onlyShortAllInAvailable
                    ? OptionalLong.of(maximumTarget) : OptionalLong.empty();
        }

        private OptionalLong fullTarget(long currentTarget, long requiredIncrease) {
            long representableIncrease = Long.MAX_VALUE - currentTarget;
            if (requiredIncrease > representableIncrease) {
                return OptionalLong.empty();
            }
            long minimumTarget = currentTarget + requiredIncrease;
            return OptionalLong.of(minimumTarget);
        }

        public ActionType getType() { return type; }
        /** Nominal full minimum, even if unaffordable; empty if it cannot fit in a long. */
        public OptionalLong getMinimumFullTarget() { return minimumFullTarget; }
        public long getMaximumTarget() { return maximumTarget; }
        public OptionalLong getShortAllInTarget() { return shortAllInTarget; }
        public boolean allows(long target) {
            if (shortAllInTarget.isPresent()) {
                long requiredAllInTarget = shortAllInTarget.getAsLong();
                return target == requiredAllInTarget;
            }
            long minimum = minimumFullTarget.orElseThrow();
            return target >= minimum && target <= maximumTarget;
        }
    }
}
