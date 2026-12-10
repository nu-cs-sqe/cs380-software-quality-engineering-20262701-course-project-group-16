package application;

import domain.model.AcceptedAction;
import domain.model.GameState;
import domain.model.Settlement;
import java.util.List;

/** Payout and statistics for a finished hand, before publishing any session changes. */
final class HandPayment {
    private final Settlement paid;
    private final MatchStatistics statistics;

    HandPayment(GameState hand, Settlement paid, List<AcceptedAction> actions) {
        this.paid = paid;
        this.statistics = MatchStatistics.start(hand).complete(hand, paid, actions);
    }

    HandCompletion completionFor(AccountTable table) {
        return table.completion(paid.getState(), statistics.completedSnapshots());
    }

    PreparedSettlement prepare(MatchStatistics totals, AccountTable table, long nextRevision) {
        HandCompletion completion = completionFor(table);
        AccountTable paidTable = table.afterPayment(completion, paid);
        return new PreparedSettlement(paid, totals.addHand(statistics), paidTable,
                completion, nextRevision);
    }
}
