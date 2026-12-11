package domain.model;

import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.stream.LongStream;
import java.util.stream.Stream;

/** Immutable round bookkeeping supplied by the engine, including raise-reopening rights. */
public final class BettingProgress {
    private final long currentBet;
    private final long lastFullRaiseSize;
    private final Set<String> playersToAct;
    private final Set<String> playersAllowedToRaise;
    private final Map<String, Long> lastDecisionTargets;

    /**
     * Raise eligibility need not be a subset of pending actors: another full raise may create
     * a new decision. GameState checks that both sets refer to players who can act.
     * @throws IllegalArgumentException for invalid amounts or blank IDs
     */
    public BettingProgress(long currentBet, long lastFullRaiseSize,
            Set<String> pending, Set<String> raise) {
        this(currentBet, lastFullRaiseSize, pending, raise, Map.of());
    }

    /**
     * Retains each active player's last voluntary decision level for cumulative reopening.
     * Forced blinds are not decisions. An empty map preserves legacy snapshot construction.
     * @throws IllegalArgumentException for invalid amounts, IDs or decision levels
     */
    public BettingProgress(long currentBet, long lastFullRaiseSize,
            Set<String> pending, Set<String> raise, Map<String, Long> lastDecisionTargets) {
        this.currentBet = currentBet;
        this.lastFullRaiseSize = lastFullRaiseSize;
        validateWagerAmounts();
        this.playersToAct = copyIds(pending);
        this.playersAllowedToRaise = copyIds(raise);
        this.lastDecisionTargets = Map.copyOf(lastDecisionTargets);
        validateDecisionTargets();
    }

    /** A lone active player facing all-ins owes only the highest live contribution. */
    static long wagerToMatch(List<PlayerState> players) {
        long activePlayers = players.stream().filter(PlayerState::canAct).count();
        boolean hasAllInPlayer = hasAllInPlayer(players);
        Stream<PlayerState> contributors = players.stream();
        if (activePlayers == 1 && hasAllInPlayer) {
            contributors = contributors.filter(PlayerState::isParticipating);
        }
        LongStream contributions = contributors.mapToLong(PlayerState::getRoundContribution);
        OptionalLong highest = contributions.max();
        return highest.orElseThrow();
    }

    private static boolean hasAllInPlayer(List<PlayerState> players) {
        for (PlayerState player : players) {
            if (player.getStatus() == PlayerStatus.ALL_IN) {
                return true;
            }
        }
        return false;
    }

    private void validateWagerAmounts() {
        if (currentBet < 0 || lastFullRaiseSize <= 0) {
            throw new IllegalArgumentException(
                    "Current bet must be nonnegative and full raise size positive.");
        }
    }

    boolean hasOpenDecisions() {
        return !playersToAct.isEmpty() || !playersAllowedToRaise.isEmpty();
    }

    boolean onlyActivePlayersHaveDecisions(Set<String> active) {
        if (!active.containsAll(playersToAct)) {
            return false;
        }
        if (!active.containsAll(playersAllowedToRaise)) {
            return false;
        }
        Set<String> recordedDecisionPlayers = lastDecisionTargets.keySet();
        return active.containsAll(recordedDecisionPlayers);
    }

    private Set<String> copyIds(Set<String> ids) {
        if (ids.stream().anyMatch(String::isBlank)) {
            throw new IllegalArgumentException("Bookkeeping requires nonblank player IDs.");
        }
        return Set.copyOf(ids);
    }

    private void validateDecisionTargets() {
        for (Map.Entry<String, Long> decision : lastDecisionTargets.entrySet()) {
            if (invalidDecisionTarget(decision)) {
                throw new IllegalArgumentException(
                        "Decision levels must name players and fit the round.");
            }
        }
    }

    private boolean invalidDecisionTarget(Map.Entry<String, Long> decision) {
        long target = decision.getValue();
        String playerId = decision.getKey();
        if (playerId.isBlank()) {
            return true;
        }
        return target < 0 || target > currentBet;
    }

    public Map<String, Long> getLastDecisionTargets() { return lastDecisionTargets; }

    public long getCurrentBet() { return currentBet; }
    public long getLastFullRaiseSize() { return lastFullRaiseSize; }
    public Set<String> getPlayersToAct() { return playersToAct; }
    public Set<String> getPlayersAllowedToRaise() { return playersAllowedToRaise; }
}
