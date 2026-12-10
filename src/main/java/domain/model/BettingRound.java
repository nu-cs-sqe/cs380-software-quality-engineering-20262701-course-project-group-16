package domain.model;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Calculates betting obligations after one accepted action. */
final class BettingRound {
    private final BettingProgress previous;
    private final AcceptedAction action;
    private final long wagerTarget;
    private final long lastFullRaiseSize;
    private final boolean fullWager;

    private BettingRound(GameState before, AcceptedAction action) {
        this.previous = before.getBettingProgress();
        this.action = action;
        ResolvedActionType type = action.getType();
        if (type == ResolvedActionType.BET || type == ResolvedActionType.RAISE) {
            wagerTarget = action.getRoundContributionAfter();
            long increase = wagerTarget - previous.getCurrentBet();
            long minimum = before.minimumFullIncrease();
            fullWager = increase >= minimum;
            lastFullRaiseSize = Math.max(increase, minimum);
        } else {
            wagerTarget = previous.getCurrentBet();
            lastFullRaiseSize = previous.getLastFullRaiseSize();
            fullWager = false;
        }
    }

    static BettingProgress after(GameState before, List<PlayerState> players,
            AcceptedAction action) {
        return new BettingRound(before, action).nextProgress(players);
    }

    private BettingProgress nextProgress(List<PlayerState> players) {
        List<PlayerState> active = players.stream().filter(PlayerState::canAct)
                .collect(Collectors.toList());
        Map<String, Long> decisions = lastDecisionTargets(active);
        List<PlayerState> opponents = active.stream()
                .filter(player -> !player.getPlayer().getId().equals(action.getPlayerId()))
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
        Map<String, Long> targets = new HashMap<>();
        for (PlayerState player : active) {
            String id = player.getPlayer().getId();
            if (id.equals(action.getPlayerId())) {
                targets.put(id, action.getRoundContributionAfter());
            } else if (previous.getLastDecisionTargets().containsKey(id)) {
                targets.put(id, previous.getLastDecisionTargets().get(id));
            }
        }
        return targets;
    }

    private Set<String> playersToAct(List<PlayerState> opponents) {
        Set<String> pending = new HashSet<>();
        for (PlayerState player : opponents) {
            String id = player.getPlayer().getId();
            if (previous.getPlayersToAct().contains(id)
                    || player.getRoundContribution() < wagerTarget) {
                pending.add(id);
            }
        }
        return pending;
    }

    private Set<String> playersAllowedToRaise(List<PlayerState> opponents) {
        Set<String> rights = new HashSet<>();
        for (PlayerState player : opponents) {
            String id = player.getPlayer().getId();
            if (fullWager || previous.getPlayersAllowedToRaise().contains(id)
                    || cumulativeRaisesReopenFor(id)) {
                rights.add(id);
            }
        }
        return rights;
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
                .map(player -> player.getPlayer().getId())
                .collect(Collectors.toSet());
        return new BettingProgress(highestContribution, lastFullRaiseSize, pending,
                Set.of(), decisions);
    }
}
