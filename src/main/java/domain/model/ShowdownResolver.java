package domain.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** Compares eligible players without mutating state or paying the pot. */
public final class ShowdownResolver {
    private final HandEvaluator evaluator;

    public ShowdownResolver() {
        this(new PokerHandEvaluator());
    }

    public ShowdownResolver(HandEvaluator evaluator) {
        this.evaluator = evaluator;
    }

    /**
     * Requires a dealt, decision-free state. Contested results require SHOWDOWN;
     * a sole remaining participant can win before the board is complete.
     * PotSettlement uses the same claimants to award each contribution layer.
     * @throws IllegalStateException for an unready/completed hand or no eligible player
     */
    public ShowdownResult resolve(GameState state) {
        return resolve(state, Set.of());
    }

    /** An ordinary showdown muck withdraws the claim, while retaining the betting record. */
    public ShowdownResult resolve(GameState state, Set<String> withdrawn) {
        requireDecisionFreeHand(state);
        List<PlayerState> eligible = eligibleContenders(state, withdrawn);
        boolean uncontested = eligible.size() == 1;
        if (!uncontested) {
            requireShowdownPhase(state);
        }
        List<String> winnerIds = winners(state, eligible).stream()
                .map(seat -> seat.getPlayer().getId()).collect(Collectors.toList());
        return new ShowdownResult(state.getHandId(), winnerIds, uncontested);
    }

    private static void requireDecisionFreeHand(GameState state) {
        if (state.getPhase() == GamePhase.SETUP || state.getPhase() == GamePhase.COMPLETION
                || !state.getBettingProgress().getPlayersToAct().isEmpty()
                || !state.getBettingProgress().getPlayersAllowedToRaise().isEmpty()) {
            throw new IllegalStateException(
                    "A result requires a dealt hand with no pending decisions.");
        }
    }

    static List<PlayerState> eligibleContenders(GameState state, Set<String> withdrawn) {
        List<PlayerState> eligible = state.getPlayerStates().stream()
                .filter(PlayerState::isParticipating).collect(Collectors.toList());
        if (!withdrawn.isEmpty()) {
            requireMuckingAllowed(state, eligible);
            removeWithdrawnHands(eligible, withdrawn);
        }
        if (eligible.isEmpty()) {
            throw new IllegalStateException("At least one eligible player is required.");
        }
        return eligible;
    }

    private static void requireMuckingAllowed(GameState state, List<PlayerState> eligible) {
        if (state.getPhase() != GamePhase.SHOWDOWN || eligible.stream()
                .anyMatch(seat -> seat.getStatus() == PlayerStatus.ALL_IN)) {
            throw new IllegalStateException("Only a non-all-in showdown permits mucking.");
        }
    }

    private static void removeWithdrawnHands(List<PlayerState> eligible, Set<String> withdrawn) {
        int claimantsBeforeWithdrawal = eligible.size();
        eligible.removeIf(seat -> withdrawn.contains(seat.getPlayer().getId()));
        int removedClaimants = claimantsBeforeWithdrawal - eligible.size();
        if (removedClaimants != withdrawn.size()) {
            throw new IllegalArgumentException("Only live hands can withdraw a claim.");
        }
    }

    private static void requireShowdownPhase(GameState state) {
        if (state.getPhase() != GamePhase.SHOWDOWN) {
            throw new IllegalStateException("Contested comparison requires the SHOWDOWN phase.");
        }
    }

    /** Returns a new list of tied winners in the order the eligible seats were supplied. */
    List<PlayerState> winners(GameState state, List<PlayerState> eligible) {
        List<PlayerState> winners = new ArrayList<>();
        winners.add(eligible.get(0));
        for (int index = 1; index < eligible.size(); index++) {
            PlayerState candidate = eligible.get(index);
            int comparison = evaluator.compare(holding(state, candidate),
                    holding(state, winners.get(0)));
            if (comparison > 0) {
                winners.clear();
            }
            if (comparison >= 0) {
                winners.add(candidate);
            }
        }
        return winners;
    }

    private static List<Card> holding(GameState state, PlayerState player) {
        List<Card> cards = new ArrayList<>(state.getCommunityCards());
        cards.addAll(player.getHoleCards());
        return cards;
    }
}
