package application;

import domain.model.CompletedStatistics;
import java.util.Map;

/** Completed hand data for atomic account storage; contains no cards or credentials. */
public final class HandCompletion {
    private final String sessionId;
    private final String handId;
    private final Map<String, AccountChange> accounts;
    private final Map<String, Long> botChanges;

    HandCompletion(String sessionId, String handId, Map<String, AccountChange> accounts,
            Map<String, Long> botChanges) {
        this.sessionId = sessionId;
        this.handId = handId;
        this.accounts = Map.copyOf(accounts);
        this.botChanges = Map.copyOf(botChanges);
    }

    public String getSessionId() { return sessionId; }
    public String getHandId() { return handId; }
    public Map<String, AccountChange> getAccounts() { return accounts; }
    public Map<String, Long> getBotChanges() { return botChanges; }

    /** Starting stack includes blinds. The ending stack includes awards and uncalled refunds. */
    static final class StackChange {
        private final long starting;
        private final long ending;

        StackChange(long starting, long ending) {
            this.starting = starting;
            this.ending = ending;
        }

        long netChange() { return Math.subtractExact(ending, starting); }
    }

    /** Account balance and statistics associated with a human player's stack change. */
    public static final class AccountChange {
        private final String accountId;
        private final long balanceBefore;
        private final StackChange stacks;
        private final long balanceAfter;
        private final CompletedStatistics statistics;

        AccountChange(String accountId, long balanceBefore, StackChange stacks,
                CompletedStatistics statistics) {
            this.accountId = accountId;
            this.balanceBefore = balanceBefore;
            this.stacks = stacks;
            this.statistics = statistics;
            long handNetChange = getNetChange();
            this.balanceAfter = Math.addExact(balanceBefore, handNetChange);
        }

        public String getAccountId() { return accountId; }
        public long getBalanceBefore() { return balanceBefore; }
        public long getStartingStack() { return stacks.starting; }
        public long getEndingStack() { return stacks.ending; }
        public long getNetChange() { return stacks.netChange(); }
        public long getBalanceAfter() { return balanceAfter; }
        public CompletedStatistics getStatistics() { return statistics; }
    }
}
