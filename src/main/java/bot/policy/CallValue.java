package bot.policy;

import java.util.OptionalDouble;

/** Public call valuation; pots exclude refunds and ineligible layers. */
public final class CallValue {
    private static final String INVALID_CALL_RISK = "Risked call chips must fit the eligible pot.";
    private final double equity;
    private final long eligiblePotAfterCall;
    private final long callRefund;

    public CallValue(double equity, long eligiblePotAfterCall, long callRefund) {
        requireValues(equity, eligiblePotAfterCall, callRefund);
        this.equity = equity;
        this.eligiblePotAfterCall = eligiblePotAfterCall;
        this.callRefund = callRefund;
    }

    private void requireValues(double equity, long pot, long refund) {
        if (!isValidEquity(equity) || pot < 0 || refund < 0) {
            throw new IllegalArgumentException("Use finite equity in [0,1] and nonnegative chips.");
        }
    }

    private boolean isValidEquity(double equity) {
        if (!Double.isFinite(equity)) {
            return false;
        }
        return equity >= 0 && equity <= 1;
    }

    public double getEquity() { return equity; }
    public long getEligiblePotAfterCall() { return eligiblePotAfterCall; }
    public long getCallRefund() { return callRefund; }

    public long riskedChips(long grossCallCost) {
        if (grossCallCost < callRefund) {
            throw new IllegalArgumentException(INVALID_CALL_RISK);
        }
        long chipsAtRisk = grossCallCost - callRefund;
        if (chipsAtRisk > eligiblePotAfterCall) {
            throw new IllegalArgumentException(INVALID_CALL_RISK);
        }
        return chipsAtRisk;
    }

    /** Empty only for a cost-free decision with no awardable pot. */
    public OptionalDouble breakEvenEquity(long grossCallCost) {
        long risk = riskedChips(grossCallCost);
        if (eligiblePotAfterCall == 0) {
            return OptionalDouble.empty();
        }
        double requiredPotShare = risk / (double) eligiblePotAfterCall;
        return OptionalDouble.of(requiredPotShare);
    }
}
