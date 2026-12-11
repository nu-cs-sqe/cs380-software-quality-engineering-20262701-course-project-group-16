package domain.model;

import java.util.HashMap;
import java.util.HashSet;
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
        long previousTarget = previous.getCurrentBet();
        boolean increasesWager = action.isWager();
        wagerTarget = increasesWager ? action.getRoundContributionAfter() : previousTarget;
        long actualIncrease = wagerTarget - previousTarget;
        long requiredIncrease = before.minimumFullIncrease();
        fullWager = actualIncrease >= requiredIncrease;
        lastFullRaiseSize = increasesWager ? Math.max(actualIncrease, requiredIncrease)
                : previous.getLastFullRaiseSize();
    }

    RoundState afterAction(List<PlayerState> players, int seat) {
        BettingProgress progress = nextProgress(players);
        Set<String> pending = progress.getPlayersToAct();
        Optional<String> nextActor = selectNextActor(players, pending, seat);
        return new RoundState(before.getPhase(), nextActor, progress);
    }

    private Optional<String> selectNextActor(List<PlayerState> players, Set<String> pending,
            int seat) {
        Optional<String> currentActor = before.getCurrentActorId();
        Optional<String> stillPending = currentActor.filter(pending::contains);
        if (stillPending.isPresent()) {
            return stillPending;
        }
        return nextPendingActor(players, pending, seat);
    }

    private Optional<String> nextPendingActor(List<PlayerState> players, Set<String> pending,
            int seat) {
        int seatCount = players.size();
        for (int distance = 1; distance <= seatCount; distance++) {
            int candidateSeat = seat + distance;
            int wrappedSeat = candidateSeat % seatCount;
            PlayerState candidate = players.get(wrappedSeat);
            String candidateId = candidate.getPlayerId();
            if (pending.contains(candidateId)) {
                return Optional.of(candidateId);
            }
        }
        return Optional.empty();
    }

    private BettingProgress nextProgress(List<PlayerState> players) {
        List<PlayerState> active = players.stream().filter(PlayerState::canAct)
                .collect(Collectors.toList());
        Map<String, Long> decisions = lastDecisionTargets(active);
        String actorId = action.getPlayerId();
        List<PlayerState> opponents = active.stream()
                .filter(player -> !player.getPlayerId().equals(actorId))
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
        String actorId = action.getPlayerId();
        long acceptedTarget = action.getRoundContributionAfter();
        targets.put(actorId, acceptedTarget);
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
        Set<String> previouslyPending = previous.getPlayersToAct();
        if (previouslyPending.contains(player.getPlayerId())) {
            return true;
        }
        long roundContribution = player.getRoundContribution();
        return roundContribution < wagerTarget;
    }

    private Set<String> playersAllowedToRaise(List<PlayerState> opponents) {
        return opponents.stream().map(PlayerState::getPlayerId)
                .filter(this::canRaise).collect(Collectors.toSet());
    }

    private boolean canRaise(String id) {
        if (fullWager) {
            return true;
        }
        Set<String> previousRaiseRights = previous.getPlayersAllowedToRaise();
        if (previousRaiseRights.contains(id)) {
            return true;
        }
        return cumulativeRaisesReopenFor(id);
    }

    private boolean cumulativeRaisesReopenFor(String id) {
        Map<String, Long> targets = previous.getLastDecisionTargets();
        if (!targets.containsKey(id)) {
            return false;
        }
        long lastDecisionTarget = targets.get(id);
        long increaseSinceLastDecision = wagerTarget - lastDecisionTarget;
        return increaseSinceLastDecision >= lastFullRaiseSize;
    }

    private BettingProgress progressWithoutRaiseOpponent(List<PlayerState> players,
            List<PlayerState> opponents, Map<String, Long> decisions) {
        long requiredBet = BettingProgress.wagerToMatch(players);
        long contenders = players.stream().filter(PlayerState::isParticipating).count();
        Set<String> pending = contenders > 1 ? opponentsOwingChips(opponents, requiredBet)
                : Set.of();
        return new BettingProgress(requiredBet, lastFullRaiseSize, pending,
                Set.of(), decisions);
    }

    private Set<String> opponentsOwingChips(List<PlayerState> opponents, long requiredBet) {
        Set<String> pending = new HashSet<>();
        for (PlayerState player : opponents) {
            long roundContribution = player.getRoundContribution();
            if (roundContribution < requiredBet) {
                pending.add(player.getPlayerId());
            }
        }
        return pending;
    }
}
