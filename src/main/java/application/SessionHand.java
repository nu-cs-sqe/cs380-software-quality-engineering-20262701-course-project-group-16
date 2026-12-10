package application;

import domain.model.*;
import java.util.*;
import java.util.function.Consumer;

/** State, accepted actions and disclosure for one deal in a table session. */
final class SessionHand {
    private GameState state;
    private Optional<ShowdownResult> result;
    private final Consumer<AcceptedAction> statistics;
    private final List<AcceptedAction> actions = new ArrayList<>();
    private Optional<ReviewedHand> review = Optional.empty();

    SessionHand(GameState opening, Consumer<AcceptedAction> statistics,
            Optional<ShowdownResult> result) {
        state = opening;
        this.statistics = statistics;
        this.result = result;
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
        ReviewedHand opened = new ReviewedHand(state, rules);
        review = Optional.of(opened);
        return opened;
    }

    boolean awaitsDisclosure() {
        return review.flatMap(ReviewedHand::nextToShow).isPresent();
    }

    void resolveWithdrawals(ShowdownResolver resolver, Set<String> withdrawn) {
        result = Optional.of(resolver.resolve(state, withdrawn));
    }

    HandPayment payment() {
        Set<String> withdrawn = review.map(ReviewedHand::withdrawnClaims).orElseGet(Set::of);
        Settlement paid = new PotSettlement().settle(state, withdrawn);
        return new HandPayment(state, paid, actions());
    }

    void paid(Settlement paid) {
        state = paid.getState();
        review.ifPresent(hand -> hand.paid(paid));
    }

    GameState openState() {
        if (result.isPresent()) {
            throw new IllegalStateException("This hand already has a result.");
        }
        return state;
    }

    GameState state() { return state; }
    Optional<ShowdownResult> result() { return result; }
    List<AcceptedAction> actions() { return List.copyOf(actions); }
    Optional<ReviewedHand> review() { return review; }
}
