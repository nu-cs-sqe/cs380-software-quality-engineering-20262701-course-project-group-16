package application;

/** Immutable account totals and the portion reserved for the next or current hand. */
public final class TableFunds {
    private final long balance;
    private final long tableChips;
    private final long sessionNetChange;
    private final long fundingLimit;

    TableFunds(long balance, long tableChips, long sessionNetChange) {
        this(balance, tableChips, sessionNetChange, balance - tableChips);
    }

    TableFunds(long balance, long tableChips, long sessionNetChange, long fundingLimit) {
        this.balance = balance;
        this.tableChips = tableChips;
        this.sessionNetChange = sessionNetChange;
        this.fundingLimit = fundingLimit;
        requireCoveredTableChips();
        requireAffordableFundingLimit();
    }

    private void requireCoveredTableChips() {
        if (balance < 0 || tableChips < 0 || tableChips > balance) {
            throw new IllegalArgumentException("Table chips must fit within the account balance.");
        }
    }

    private void requireAffordableFundingLimit() {
        if (fundingLimit < 0 || fundingLimit > getAvailableChips()) {
            throw new IllegalArgumentException("Funding limit must fit the available balance.");
        }
    }

    void requireTopUp(long chips) {
        if (!isWithinTopUpRange(chips)) {
            throw new IllegalArgumentException("Choose an amount within the funding range.");
        }
    }

    private boolean isWithinTopUpRange(long chips) {
        if (chips < getMinimumTopUp()) {
            return false;
        }
        return chips <= getMaximumTopUp();
    }

    public long getBalance() { return balance; }
    public long getTableChips() { return tableChips; }
    public long getAvailableChips() { return balance - tableChips; }
    public long getSessionNetChange() { return sessionNetChange; }
    /** Smallest positive addition that funds a stack of at least the minimum buy-in. */
    public long getMinimumTopUp() {
        long chipsToMinimumBuyIn = BuyInLimits.MINIMUM - tableChips;
        return Math.max(1, chipsToMinimumBuyIn);
    }

    /** Largest affordable addition, or zero when the minimum cannot be reached. */
    public long getMaximumTopUp() {
        long minimumTopUp = getMinimumTopUp();
        return fundingLimit < minimumTopUp ? 0 : fundingLimit;
    }

    /** An empty stack can be funded within the current top-up limits. */
    public boolean needsTopUp() {
        if (tableChips != 0) {
            return false;
        }
        return getMaximumTopUp() > 0;
    }

    public boolean needsRecovery() { return tableChips == 0 && balance < BuyInLimits.MINIMUM; }
}
