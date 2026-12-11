package domain.model;

import java.util.List;
import java.util.Map;
import java.util.Set;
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
        boolean loneActive = players.stream().filter(PlayerState::canAct).count() == 1;
        boolean facingAllIn = players.stream().anyMatch(player ->
                player.getStatus() == PlayerStatus.ALL_IN);
        boolean onlyLiveBets = loneActive && facingAllIn;
        Stream<PlayerState> contributors = players.stream();
        if (onlyLiveBets) {
            contributors = contributors.filter(PlayerState::isParticipating);
        }
        return contributors.mapToLong(PlayerState::getRoundContribution).max().orElseThrow();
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
        return active.containsAll(playersToAct) && active.containsAll(playersAllowedToRaise)
                && active.containsAll(lastDecisionTargets.keySet());
    }

    private Set<String> copyIds(Set<String> ids) {
        if (ids.stream().anyMatch(String::isBlank)) {
            throw new IllegalArgumentException("Bookkeeping requires nonblank player IDs.");
        }
        return Set.copyOf(ids);
    }

    private void validateDecisionTargets() {
        if (lastDecisionTargets.entrySet().stream().anyMatch(this::invalidDecisionTarget)) {
            throw new IllegalArgumentException(
                    "Decision levels must name players and fit the round.");
        }
    }

    private boolean invalidDecisionTarget(Map.Entry<String, Long> decision) {
        long target = decision.getValue();
        return decision.getKey().isBlank() || target < 0 || target > currentBet;
    }

    public Map<String, Long> getLastDecisionTargets() { return lastDecisionTargets; }

    public long getCurrentBet() { return currentBet; }
    public long getLastFullRaiseSize() { return lastFullRaiseSize; }
    public Set<String> getPlayersToAct() { return playersToAct; }
    public Set<String> getPlayersAllowedToRaise() { return playersAllowedToRaise; }
}
