package domain.model;

import domain.model.StatsAction.Outcome;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static domain.model.HandParticipation.NO_FLOP;
import static domain.model.HandParticipation.SHOWDOWN;
import static org.junit.jupiter.api.Assertions.*;

@Tag("integration")
class PlayStatsCopyTest {
    @Test
    void copyKeepsTotalsPendingActionsAndCompletedIdsIndependent() {
        PlayStats original = new PlayStats();
        original.beginHand("first", true);
        original.completeHand("first", NO_FLOP, 0, 0);
        original.beginHand("second", true);
        original.recordAction(new StatsAction(Outcome.ACCEPTED,
                new ResolvedAction(BettingStreet.PREFLOP, ResolvedActionType.CALL, 20),
                new StatsContext(PreflopRaiseType.NONE, false, false, false)));
        PlayStats copy = original.copy();
        copy.completeHand("second", NO_FLOP, 0, 0);
        assertEquals(2, copy.getHandsPlayed());
        assertEquals(50, copy.getVpipPercent().orElseThrow());
        assertEquals(1, original.getHandsPlayed());
        assertThrows(IllegalStateException.class, () -> copy.beginHand("first", true));
        copy.beginHand("third", true);
        copy.completeHand("third", NO_FLOP, 0, 0);
        original.completeHand("second", NO_FLOP, 0, 0);
        original.beginHand("third", false);
        original.completeHand("third", NO_FLOP, 0, 0);
        assertEquals(2, original.getHandsPlayed());
        assertEquals(3, copy.getHandsPlayed());
    }
    @Test
    void rejectsContradictoryCBetContextsInEitherObservationOrder() {
        PlayStats stats = new PlayStats();
        stats.beginHand("context", true);
        stats.recordAction(new StatsAction(Outcome.ACCEPTED,
                new ResolvedAction(BettingStreet.FLOP, ResolvedActionType.CALL, 5),
                new StatsContext(PreflopRaiseType.NONE, false, false, true)));
        StatsAction openingCheck = new StatsAction(Outcome.ACCEPTED,
                new ResolvedAction(BettingStreet.FLOP, ResolvedActionType.CHECK, 0),
                new StatsContext(PreflopRaiseType.NONE, false, true, false));
        assertThrows(IllegalArgumentException.class, () -> stats.recordAction(openingCheck));
        stats.recordAction(new StatsAction(Outcome.ACCEPTED,
                new ResolvedAction(BettingStreet.RIVER, ResolvedActionType.CHECK, 0),
                new StatsContext(PreflopRaiseType.NONE, false, false, false)));
        stats.completeHand("context", SHOWDOWN, 0, 0);
        assertEquals(0, stats.getFoldToFlopCBetPercent().orElseThrow());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
        "FLOP_WITHOUT_SHOWDOWN, 0, 0", "SHOWDOWN, 0, 0", "NO_FLOP, 1, 0", "NO_FLOP, 0, 1"
    })
    void rejectsEveryOutcomeForAnUndealtSeatWithoutChangingTotals(
            HandParticipation participation, long payout, long refund) {
        PlayStats stats = new PlayStats();
        stats.beginHand("not-dealt", false);
        assertThrows(IllegalArgumentException.class,
                () -> stats.completeHand("not-dealt", participation, payout, refund));
        stats.completeHand("not-dealt", NO_FLOP, 0, 0);
        assertEquals(0, stats.getHandsPlayed());
    }
}
