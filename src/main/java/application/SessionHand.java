package application;

import domain.model.*;
import java.util.*;

/** State, opening stacks, accepted actions and disclosure for one deal in a table session. */
final class SessionHand {
    private GameState state;
    private Optional<ShowdownResult> result;
    private final HandStatistics statistics;
    private final Map<String, Long> openingStacks;
    private final List<AcceptedAction> actions = new ArrayList<>();
    private Optional<ReviewedHand> review = Optional.empty();

    SessionHand(GameState opening, HandStatistics statistics,
            Optional<ShowdownResult> result) {
        state = opening;
        this.statistics = statistics;
        this.result = result;
        openingStacks = TableRoster.startingStacks(opening);
    }

    void accept(AcceptedAction action, GameState next, Optional<ShowdownResult> comparison) {
        statistics.accept(action);
        state = next;
        result = comparison;
        actions.add(action);
    }

    ReviewedHand beginReview(Set<ReviewedHand.Rule> rules) {
        if (review.isPresent() || !actions.isEmpty()) {
            throw new IllegalStateException("Start the review with the deal.");
        }
        ReviewedHand opened = new ReviewedHand(state, openingStacks, rules);
        review = Optional.of(opened);
        return opened;
    }

    boolean awaitsDisclosure() {
        return review.flatMap(ReviewedHand::nextToShow).isPresent();
    }

    void resolveWithdrawals(ShowdownResolver resolver, Set<String> withdrawn) {
        ShowdownResult recalculated = resolver.resolve(state, withdrawn);
        result = Optional.of(recalculated);
    }

    HandPayment payment() {
        Set<String> withdrawn = review.map(ReviewedHand::withdrawnClaims).orElseGet(Set::of);
        PotSettlement settlement = new PotSettlement();
        Settlement paid = settlement.settle(state, withdrawn);
        return new HandPayment(this, paid);
    }

    void paid(Settlement paid) {
        state = paid.getState();
        review.ifPresent(hand -> hand.paid(paid));
    }

    MatchStatistics completedStatistics(Settlement paid) {
        return statistics.complete(state, paid, actions);
    }

    GameState openState() {
        if (result.isPresent()) {
            throw new IllegalStateException("This hand already has a result.");
        }
        return state;
    }

    GameState state() { return state; }
    Map<String, Long> openingStacks() { return openingStacks; }
    Optional<ShowdownResult> result() { return result; }
    List<AcceptedAction> actions() { return List.copyOf(actions); }
    Optional<ReviewedHand> review() { return review; }
}
