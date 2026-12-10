package application;

import domain.model.Settlement;

/** Save on a background worker, then publish through the owning SetupSession. */
public final class PreparedSettlement {
    private final Settlement paid;
    private final MatchStatistics completed;
    private final AccountTable paidTable;
    private final HandCompletion completion;
    private final long nextRevision;
    private volatile boolean saved;

    PreparedSettlement(Settlement paid, MatchStatistics completed,
            AccountTable paidTable, HandCompletion completion, long nextRevision) {
        this.paid = paid;
        this.completed = completed;
        this.paidTable = paidTable;
        this.completion = completion;
        this.nextRevision = nextRevision;
    }

    /** Performs storage only. A failed write can be retried with this same token. */
    public synchronized void save() {
        if (!saved) {
            paidTable.save(completion);
            saved = true;
        }
    }

    public boolean isSaved() { return saved; }
    HandCompletion completion() { return completion; }
    Settlement paid() { return paid; }
    MatchStatistics completed() { return completed; }
    AccountTable paidTable() { return paidTable; }
    long nextRevision() { return nextRevision; }
}
