package application;

import domain.model.*;
import java.util.Map;

/** Payout and statistics for a finished hand, before publishing any session changes. */
final class HandPayment {
    private final Settlement paid;
    private final MatchStatistics statistics;
    private final Map<String, Long> openingStacks;

    HandPayment(SessionHand hand, Settlement paid) {
        this.paid = paid;
        statistics = hand.completedStatistics(paid);
        openingStacks = hand.openingStacks();
    }

    HandCompletion completionFor(AccountTable table) {
        GameState paidHand = paid.getState();
        Map<String, CompletedStatistics> completed = statistics.completedSnapshots();
        return table.completion(paidHand, openingStacks, completed);
    }

    MatchStatistics addTo(MatchStatistics totals) { return totals.addHand(statistics); }
    Settlement paid() { return paid; }
}
