package domain.model;

/** The hand-level indicators and individual action counts for one completed hand. */
final class HandTally {
    private final long[] counts = new long[Statistic.values().length];

    long count(Statistic statistic) {
        return counts[statistic.ordinal()];
    }

    void recordDealtHandOutcome(HandParticipation participation, long contestedShowdownPayout) {
        markHand(Statistic.HANDS);
        if (participation.sawFlop()) {
            markHand(Statistic.SAW_FLOP);
        }
        if (participation == HandParticipation.SHOWDOWN) {
            markHand(Statistic.SHOWDOWN);
        }
        if (contestedShowdownPayout > 0) {
            markHand(Statistic.SHOWDOWN_PAYOUT);
        }
    }

    void recordAction(StatsAction action) {
        BettingStreet street = action.getStreet();
        ResolvedActionType type = action.getType();
        StatsContext context = action.getContext();
        if (street == BettingStreet.PREFLOP) {
            recordPreflopAction(type, context);
        } else {
            recordPostflopAction(type, context);
        }
    }

    private void recordPreflopAction(ResolvedActionType type, StatsContext context) {
        if (type == ResolvedActionType.CALL || type == ResolvedActionType.RAISE) {
            markHand(Statistic.VPIP);
        }
        if (type == ResolvedActionType.RAISE) {
            markHand(Statistic.PFR);
        }
        if (context.hasThreeBetOpportunity()) {
            markHand(Statistic.THREE_BET_OPPORTUNITY);
        }
        if (context.getPreflopRaiseType() == PreflopRaiseType.THREE_BET) {
            markHand(Statistic.THREE_BET);
        }
    }

    private void recordPostflopAction(ResolvedActionType type, StatsContext context) {
        countPostflopAction(type);
        if (context.hasFlopCBetOpportunity()) {
            recordFlopCBetDecision(type);
        }
        if (context.hasFacedFlopCBetOpportunity()) {
            recordResponseToFlopCBet(type);
        }
    }

    private void recordFlopCBetDecision(ResolvedActionType type) {
        markHand(Statistic.FLOP_CBET_OPPORTUNITY);
        if (type == ResolvedActionType.BET) {
            markHand(Statistic.FLOP_CBET);
        }
    }

    private void recordResponseToFlopCBet(ResolvedActionType type) {
        markHand(Statistic.FACED_CBET);
        if (type == ResolvedActionType.FOLD) {
            markHand(Statistic.FOLD_TO_CBET);
        }
    }

    private void countPostflopAction(ResolvedActionType type) {
        switch (type) {
            case BET:
                countAction(Statistic.POSTFLOP_BETS);
                break;
            case RAISE:
                countAction(Statistic.POSTFLOP_RAISES);
                break;
            case CALL:
                countAction(Statistic.POSTFLOP_CALLS);
                break;
            case FOLD:
                countAction(Statistic.POSTFLOP_FOLDS);
                break;
            default:
                break;
        }
    }

    private void markHand(Statistic statistic) {
        counts[statistic.ordinal()] = 1L;
    }

    private void countAction(Statistic statistic) {
        counts[statistic.ordinal()]++;
    }
}
