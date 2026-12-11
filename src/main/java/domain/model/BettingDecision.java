package domain.model;

import java.util.Optional;
import java.util.Set;

/** Legal options and accepted actions for one player in one betting snapshot. */
final class BettingDecision {
    private static final String INVALID_WAGER = "Choose a legal wager type and target.";
    private final GameState state;
    private final PlayerState actor;

    BettingDecision(GameState state, PlayerState actor) {
        this.state = state;
        this.actor = actor;
    }

    LegalActions legalActions() {
        long cost = callCost();
        Optional<LegalActions.Wager> wagerLimits = wager();
        return LegalActions.forDecision(cost, wagerLimits);
    }

    AcceptedAction accept(ActionRequest request) {
        long chipsAdded = chipsAdded(request);
        ResolvedActionType type = request.getType().resolvedType();
        long previousContribution = actor.getRoundContribution();
        long contributionAfter = previousContribution + chipsAdded;
        boolean becameAllIn = commitsRemainingStack(chipsAdded);
        GamePhase phase = state.getPhase();
        Optional<BettingStreet> bettingStreet = phase.bettingStreet();
        BettingStreet street = bettingStreet.orElseThrow();
        ResolvedAction action = new ResolvedAction(street, type, chipsAdded);
        StatsContext context = contextFor(type);
        StatsAction observation = new StatsAction(StatsAction.Outcome.ACCEPTED, action, context);
        String handId = state.getHandId();
        return new AcceptedAction(handId, actor.getPlayerId(), observation, contributionAfter,
                becameAllIn);
    }

    private boolean commitsRemainingStack(long chipsAdded) {
        if (chipsAdded <= 0) {
            return false;
        }

        Player player = actor.getPlayer();
        long remainingStack = player.getChipStack();
        return chipsAdded == remainingStack;
    }

    private long chipsAdded(ActionRequest request) {
        long call = callCost();
        switch (request.getType()) {
            case FOLD:
                return 0;
            case CHECK:
                if (call != 0) {
                    throw new IllegalArgumentException("Call or fold when chips are owed.");
                }
                return 0;
            case CALL:
                if (call == 0) {
                    throw new IllegalArgumentException("Nothing is owed; check instead.");
                }
                return call;
            default:
                return wagerDelta(request);
        }
    }

    private long callCost() {
        long currentTarget = state.getCurrentBet();
        long roundContribution = actor.getRoundContribution();
        long chipsOwed = currentTarget - roundContribution;
        Player player = actor.getPlayer();
        long stack = player.getChipStack();
        return Math.min(chipsOwed, stack);
    }

    private long wagerDelta(ActionRequest request) {
        long target = request.getTargetAmount().orElseThrow();
        Optional<LegalActions.Wager> availableWager = wager();
        LegalActions.Wager limits = availableWager.orElseThrow(() ->
                new IllegalArgumentException("This player cannot increase the wager."));
        ActionType requestedType = request.getType();
        if (requestedType != limits.getType()) {
            throw new IllegalArgumentException(INVALID_WAGER);
        }
        if (!limits.allows(target)) {
            throw new IllegalArgumentException(INVALID_WAGER);
        }
        long roundContribution = actor.getRoundContribution();
        return target - roundContribution;
    }

    private Optional<LegalActions.Wager> wager() {
        if (!canWager()) {
            return Optional.empty();
        }
        long current = state.getCurrentBet();
        ActionType wagerType = current == 0 ? ActionType.BET : ActionType.RAISE;
        long minimumIncrease = state.minimumFullIncrease();
        long allInTarget = maximumTarget();
        LegalActions.Wager limits = new LegalActions.Wager(
                wagerType, current, minimumIncrease, allInTarget);
        return Optional.of(limits);
    }

    private boolean canWager() {
        if (isUnopenedPreflop()) {
            return false;
        }
        if (!hasWagerRights()) {
            return false;
        }
        return canIncreaseCurrentBet();
    }

    private boolean isUnopenedPreflop() {
        if (state.getPhase() != GamePhase.PREFLOP) {
            return false;
        }
        long currentTarget = state.getCurrentBet();
        return currentTarget == 0;
    }

    private boolean canIncreaseCurrentBet() {
        long allInTarget = maximumTarget();
        long currentTarget = state.getCurrentBet();
        return allInTarget > currentTarget;
    }

    private long maximumTarget() {
        long roundContribution = actor.getRoundContribution();
        Player player = actor.getPlayer();
        long remainingStack = player.getChipStack();
        return roundContribution + remainingStack;
    }

    private boolean hasWagerRights() {
        BettingProgress progress = state.getBettingProgress();
        Set<String> raiseRights = progress.getPlayersAllowedToRaise();
        if (!raiseRights.contains(actor.getPlayerId())) {
            return false;
        }
        long activePlayers = 0;
        for (PlayerState player : state.getPlayerStates()) {
            if (player.canAct()) {
                activePlayers++;
            }
        }
        return activePlayers > 1;
    }

    private StatsContext contextFor(ResolvedActionType type) {
        if (state.getPhase() == GamePhase.PREFLOP) {
            return preflopContext(type);
        }
        if (state.getPhase() == GamePhase.FLOP) {
            return flopContext();
        }
        return StatsContext.none();
    }

    private StatsContext preflopContext(ResolvedActionType type) {
        BettingHistory history = state.getBettingHistory();
        PreflopRaiseType level = type == ResolvedActionType.RAISE
                ? history.nextRaiseType() : PreflopRaiseType.NONE;
        boolean threeBetOpportunity = hasThreeBetOpportunity(type, history);
        return StatsContext.preflop(level, threeBetOpportunity);
    }

    private boolean hasThreeBetOpportunity(ResolvedActionType type, BettingHistory history) {
        if (type == ResolvedActionType.CHECK) {
            return false;
        }
        if (history.getPreflopRaiseCount() != 1) {
            return false;
        }
        return canWager();
    }

    private StatsContext flopContext() {
        String playerId = actor.getPlayerId();
        BettingHistory history = state.getBettingHistory();
        Optional<String> aggressor = history.getFinalPreflopAggressorId();
        if (aggressor.filter(playerId::equals).isPresent()) {
            return flopOpeningContext();
        }
        if (facesOriginalContinuationBet(history)) {
            return StatsContext.facingFlopCBet();
        }
        return StatsContext.none();
    }

    private StatsContext flopOpeningContext() {
        if (state.getCurrentBet() != 0) {
            return StatsContext.none();
        }
        if (!canWager()) {
            return StatsContext.none();
        }
        return StatsContext.flopCBetOpportunity();
    }

    private boolean facesOriginalContinuationBet(BettingHistory history) {
        long continuationBet = history.getFlopCBetAmount().orElse(0);
        if (continuationBet <= 0) {
            return false;
        }
        long currentTarget = state.getCurrentBet();
        if (currentTarget != continuationBet) {
            return false;
        }
        long roundContribution = actor.getRoundContribution();
        return roundContribution < currentTarget;
    }
}
