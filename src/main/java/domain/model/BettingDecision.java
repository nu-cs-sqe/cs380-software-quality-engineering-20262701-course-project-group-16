package domain.model;

import java.util.Optional;

/** Legal options and accepted actions for one player in one betting snapshot. */
final class BettingDecision {
    private final GameState state;
    private final PlayerState actor;

    BettingDecision(GameState state, PlayerState actor) {
        this.state = state;
        this.actor = actor;
    }

    LegalActions legalActions() {
        return LegalActions.forDecision(callCost(), wager());
    }

    AcceptedAction accept(ActionRequest request) {
        long chipsAdded = chipsAdded(request);
        ResolvedActionType type = request.getType().resolvedType();
        long contributionAfter = actor.getRoundContribution() + chipsAdded;
        boolean becameAllIn = chipsAdded > 0 && chipsAdded == actor.getPlayer().getChipStack();
        BettingStreet street = state.getPhase().bettingStreet().orElseThrow();
        ResolvedAction action = new ResolvedAction(street, type, chipsAdded);
        StatsAction observation = new StatsAction(StatsAction.Outcome.ACCEPTED, action,
                contextFor(type));
        return new AcceptedAction(state.getHandId(), actor.getPlayer().getId(), observation,
                contributionAfter, becameAllIn);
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
        long chipsOwed = state.getCurrentBet() - actor.getRoundContribution();
        long stack = actor.getPlayer().getChipStack();
        return Math.min(chipsOwed, stack);
    }

    private long wagerDelta(ActionRequest request) {
        long target = request.getTargetAmount().orElseThrow();
        LegalActions.Wager limits = wager().orElseThrow(() ->
                new IllegalArgumentException("This player cannot increase the wager."));
        if (request.getType() != limits.getType() || !limits.allows(target)) {
            throw new IllegalArgumentException("Choose a legal wager type and target.");
        }
        return target - actor.getRoundContribution();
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
        boolean unopenedPreflop = state.getPhase() == GamePhase.PREFLOP
                && state.getCurrentBet() == 0;
        return !unopenedPreflop && hasWagerRights() && maximumTarget() > state.getCurrentBet();
    }

    private long maximumTarget() {
        return actor.getRoundContribution() + actor.getPlayer().getChipStack();
    }

    private boolean hasWagerRights() {
        boolean allowed = state.getBettingProgress().getPlayersAllowedToRaise()
                .contains(actor.getPlayerId());
        return allowed && state.getPlayerStates().stream().filter(PlayerState::canAct).count() > 1;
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
        boolean threeBetOpportunity = type != ResolvedActionType.CHECK
                && history.getPreflopRaiseCount() == 1
                && canWager();
        return StatsContext.preflop(level, threeBetOpportunity);
    }

    private StatsContext flopContext() {
        String playerId = actor.getPlayer().getId();
        BettingHistory history = state.getBettingHistory();
        boolean isAggressor = history.getFinalPreflopAggressorId()
                .filter(playerId::equals).isPresent();
        if (isAggressor) {
            boolean canOpen = state.getCurrentBet() == 0 && canWager();
            return canOpen ? StatsContext.flopCBetOpportunity() : StatsContext.none();
        }
        long cBet = history.getFlopCBetAmount().orElse(0);
        boolean facing = cBet > 0 && state.getCurrentBet() == cBet
                && actor.getRoundContribution() < state.getCurrentBet();
        return facing ? StatsContext.facingFlopCBet() : StatsContext.none();
    }
}
