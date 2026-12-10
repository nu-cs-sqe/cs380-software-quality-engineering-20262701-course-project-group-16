package domain.model;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** Calculates betting obligations after one accepted action. */
final class BettingRound {
    private final GameState before;
    private final BettingProgress previous;
    private final AcceptedAction action;
    private final long wagerTarget;
    private final long lastFullRaiseSize;
    private final boolean fullWager;

    BettingRound(GameState before, AcceptedAction action) {
        this.before = before;
        this.previous = before.getBettingProgress();
        this.action = action;
        long current = previous.getCurrentBet();
        wagerTarget = action.isWager() ? action.getRoundContributionAfter() : current;
        long increase = wagerTarget - current;
        long minimum = before.minimumFullIncrease();
        fullWager = increase >= minimum;
        lastFullRaiseSize = action.isWager() ? Math.max(increase, minimum)
                : previous.getLastFullRaiseSize();
    }

    RoundState afterAction(List<PlayerState> players, int seat) {
        BettingProgress progress = nextProgress(players);
        Set<String> pending = progress.getPlayersToAct();
        Optional<String> nextActor = before.getCurrentActorId().filter(pending::contains)
                .or(() -> nextPendingActor(players, pending, seat));
        return new RoundState(before.getPhase(), nextActor, progress);
    }

    private Optional<String> nextPendingActor(List<PlayerState> players, Set<String> pending,
            int seat) {
        for (int distance = 1; distance <= players.size(); distance++) {
            PlayerState candidate = players.get((seat + distance) % players.size());
            if (pending.contains(candidate.getPlayerId())) {
                return Optional.of(candidate.getPlayerId());
            }
        }
        return Optional.empty();
    }

    private BettingProgress nextProgress(List<PlayerState> players) {
        List<PlayerState> active = players.stream().filter(PlayerState::canAct)
                .collect(Collectors.toList());
        Map<String, Long> decisions = lastDecisionTargets(active);
        List<PlayerState> opponents = active.stream()
                .filter(player -> !player.getPlayerId().equals(action.getPlayerId()))
                .collect(Collectors.toList());
        if (active.size() < 2) {
            return progressWithoutRaiseOpponent(players, opponents, decisions);
        }
        Set<String> pending = playersToAct(opponents);
        Set<String> raiseRights = pending.isEmpty() ? Set.of() : playersAllowedToRaise(opponents);
        return new BettingProgress(wagerTarget, lastFullRaiseSize,
                pending, raiseRights, decisions);
    }

    private Map<String, Long> lastDecisionTargets(List<PlayerState> active) {
        Map<String, Long> targets = new HashMap<>(previous.getLastDecisionTargets());
        targets.put(action.getPlayerId(), action.getRoundContributionAfter());
        Set<String> activeIds = active.stream().map(PlayerState::getPlayerId)
                .collect(Collectors.toSet());
        targets.keySet().retainAll(activeIds);
        return targets;
    }

    private Set<String> playersToAct(List<PlayerState> opponents) {
        return opponents.stream().filter(this::needsDecision)
                .map(PlayerState::getPlayerId).collect(Collectors.toSet());
    }

    private boolean needsDecision(PlayerState player) {
        return previous.getPlayersToAct().contains(player.getPlayerId())
                || player.getRoundContribution() < wagerTarget;
    }

    private Set<String> playersAllowedToRaise(List<PlayerState> opponents) {
        return opponents.stream().map(PlayerState::getPlayerId)
                .filter(this::canRaise).collect(Collectors.toSet());
    }

    private boolean canRaise(String id) {
        return fullWager || previous.getPlayersAllowedToRaise().contains(id)
                || cumulativeRaisesReopenFor(id);
    }

    private boolean cumulativeRaisesReopenFor(String id) {
        Map<String, Long> targets = previous.getLastDecisionTargets();
        return targets.containsKey(id) && wagerTarget - targets.get(id) >= lastFullRaiseSize;
    }

    private BettingProgress progressWithoutRaiseOpponent(List<PlayerState> players,
            List<PlayerState> opponents, Map<String, Long> decisions) {
        long highestContribution = players.stream().mapToLong(PlayerState::getRoundContribution)
                .max().orElseThrow();
        // Folded chips count toward the recorded wager. Only live bets can require a response.
        long liveBet = players.stream().filter(PlayerState::isParticipating)
                .mapToLong(PlayerState::getRoundContribution).max().orElse(0);
        Set<String> pending = opponents.stream()
                .filter(player -> player.getRoundContribution() < liveBet)
                .map(PlayerState::getPlayerId)
                .collect(Collectors.toSet());
        return new BettingProgress(highestContribution, lastFullRaiseSize, pending,
                Set.of(), decisions);
    }
}
