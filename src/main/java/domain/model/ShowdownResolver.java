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
        List<PlayerState> eligible = eligibleContenders(state, withdrawn);
        boolean uncontested = eligible.size() == 1;
        List<PlayerState> winningSeats = winners(state, eligible);
        List<String> winnerIds = winningSeats.stream()
                .map(PlayerState::getPlayerId).collect(Collectors.toList());
        return new ShowdownResult(state.getHandId(), winnerIds, uncontested);
    }

    private void requireDecisionFreeHand(GameState state) {
        if (!isDecisionFreeHand(state)) {
            throw new IllegalStateException(
                    "A result requires a dealt hand with no pending decisions.");
        }
    }

    private boolean isDecisionFreeHand(GameState state) {
        GamePhase phase = state.getPhase();
        if (phase == GamePhase.SETUP || phase == GamePhase.COMPLETION) {
            return false;
        }
        BettingProgress betting = state.getBettingProgress();
        return !betting.hasOpenDecisions();
    }

    List<PlayerState> eligibleContenders(GameState state, Set<String> withdrawn) {
        requireDecisionFreeHand(state);
        List<PlayerState> eligible = state.getPlayerStates().stream()
                .filter(PlayerState::isParticipating).collect(Collectors.toList());
        if (!withdrawn.isEmpty()) {
            requireMuckingAllowed(state, eligible);
            removeWithdrawnHands(eligible, withdrawn);
        }
        if (eligible.isEmpty()) {
            throw new IllegalStateException("At least one eligible player is required.");
        }
        if (eligible.size() > 1) {
            requireShowdownPhase(state);
        }
        return eligible;
    }

    private void requireMuckingAllowed(GameState state, List<PlayerState> eligible) {
        if (state.getPhase() != GamePhase.SHOWDOWN || hasAllInClaimant(eligible)) {
            throw new IllegalStateException("Only a non-all-in showdown permits mucking.");
        }
    }

    private boolean hasAllInClaimant(List<PlayerState> eligible) {
        for (PlayerState seat : eligible) {
            if (seat.getStatus() == PlayerStatus.ALL_IN) {
                return true;
            }
        }
        return false;
    }

    private void removeWithdrawnHands(List<PlayerState> eligible, Set<String> withdrawn) {
        int claimantsBeforeWithdrawal = eligible.size();
        eligible.removeIf(seat -> withdrawn.contains(seat.getPlayerId()));
        int remainingClaimants = eligible.size();
        int removedClaimants = claimantsBeforeWithdrawal - remainingClaimants;
        if (removedClaimants != withdrawn.size()) {
            throw new IllegalArgumentException("Only live hands can withdraw a claim.");
        }
    }

    private void requireShowdownPhase(GameState state) {
        if (state.getPhase() != GamePhase.SHOWDOWN) {
            throw new IllegalStateException("Contested comparison requires the SHOWDOWN phase.");
        }
    }

    /** Returns a new list of tied winners in the order the eligible seats were supplied. */
    List<PlayerState> winners(GameState state, List<PlayerState> eligible) {
        List<PlayerState> winners = new ArrayList<>();
        PlayerState firstContender = eligible.get(0);
        winners.add(firstContender);
        for (int index = 1; index < eligible.size(); index++) {
            PlayerState candidate = eligible.get(index);
            List<Card> challenger = holding(state, candidate);
            PlayerState leader = winners.get(0);
            List<Card> leadingHand = holding(state, leader);
            int comparison = evaluator.compare(challenger, leadingHand);
            if (comparison > 0) {
                winners.clear();
            }
            if (comparison >= 0) {
                winners.add(candidate);
            }
        }
        return winners;
    }

    private List<Card> holding(GameState state, PlayerState player) {
        List<Card> cards = new ArrayList<>(state.getCommunityCards());
        List<Card> holeCards = player.getHoleCards();
        cards.addAll(holeCards);
        return cards;
    }
}
