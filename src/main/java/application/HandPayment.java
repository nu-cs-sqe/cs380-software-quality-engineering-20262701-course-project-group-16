package application;

import domain.model.AcceptedAction;
import domain.model.GameState;
import domain.model.Settlement;
import java.util.List;
import java.util.Optional;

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

    PreparedSettlement prepare(MatchStatistics totals, Optional<AccountTable> accounts,
            Optional<ProfileMatch> profiles, long nextRevision) {
        if (accounts.isPresent()) {
            AccountTable table = accounts.orElseThrow();
            HandCompletion completion = completionFor(table);
            AccountTable next = table.afterPayment(completion, paid);
            return new PreparedSettlement(paid, totals.addHand(statistics), Optional.of(next),
                    Optional.of(completion), () -> table.save(completion), nextRevision);
        }
        return new PreparedSettlement(paid, totals.addHand(statistics), Optional.empty(),
                Optional.empty(), () -> profiles.ifPresent(profile -> profile.save(statistics)),
                nextRevision);
    }
}
