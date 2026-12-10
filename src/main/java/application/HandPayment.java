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
        this.statistics = new MatchStatistics(hand).complete(hand, paid, actions);
    }

    HandCompletion completionFor(AccountTable table) {
        return table.completion(paid.getState(), statistics.completedSnapshots());
    }

    MatchStatistics addTo(MatchStatistics totals) { return totals.addHand(statistics); }
    Settlement paid() { return paid; }
}
