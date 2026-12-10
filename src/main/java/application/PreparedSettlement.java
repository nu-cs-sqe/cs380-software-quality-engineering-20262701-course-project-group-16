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

    PreparedSettlement(HandPayment payment, MatchStatistics totals, AccountTable table,
            long nextRevision) {
        paid = payment.paid();
        completion = payment.completionFor(table);
        paidTable = table.afterPayment(completion, paid);
        completed = payment.addTo(totals);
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
