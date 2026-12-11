package application;

import domain.model.ActionRequest;
import domain.model.ActionType;
import domain.model.GameConfig;
import domain.model.GamePhase;
import java.util.OptionalDouble;
import java.util.Random;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

@Tag("integration")
class FullBettingIntegrationTest {
    private static final String PREFLOP_RAISE_PERCENT = "pfr";
    private static final String THREE_BET_PERCENT = "threeBet";
    private static final String AGGRESSION_FACTOR = "af";
    private static final String AGGRESSION_FREQUENCY_PERCENT = "afq";
    private static final String FLOP_CONTINUATION_BET_PERCENT = "cBet";
    private static final String FOLD_TO_FLOP_CONTINUATION_BET_PERCENT = "foldCBet";
    private static final String WENT_TO_SHOWDOWN_PERCENT = "wtsd";
    private static final String WON_AT_SHOWDOWN_PERCENT = "wsd";

    @Test
    void raisedPreflopAndBetsCallsRaisesOnLaterStreetsReachPaidStatistics() {
        SetupSession session = started();
        act(session, ActionType.RAISE, 40);
        while (view(session).getPhase() == GamePhase.PREFLOP) respond(session);
        act(session, ActionType.BET, 20); // seat1
        act(session, ActionType.RAISE, 60); // seat2
        for (int i = 0; i < 5; i++) act(session, ActionType.CALL, 0);
        assertEquals(GamePhase.TURN, view(session).getPhase());
        assertEquals(600, view(session).getPot());
        act(session, ActionType.BET, 80);
        for (int i = 0; i < 5; i++) act(session, ActionType.CALL, 0);
        assertEquals(GamePhase.RIVER, view(session).getPhase());
        act(session, ActionType.BET, 100); // seat1
        act(session, ActionType.FOLD, 0); // seat2
        act(session, ActionType.CALL, 0); // seat3
        act(session, ActionType.FOLD, 0); // seat4
        act(session, ActionType.CALL, 0); // seat5
        act(session, ActionType.CALL, 0); // seat0
        assertEquals(1480, view(session).getPot());
        assertEquals(4, session.getResult().orElseThrow().getWinnerIds().size());
        assertTrue(session.getStatistics().values().stream()
                .allMatch(s -> s.getHandsPlayed() == 0));
        session.settleHand();
        for (int seat : new int[]{0, 1, 3, 5}) {
            assertEquals(1090, view(session).getPlayers().get(seat).getChipStack());
            assertEquals(100, rateAtSeat(session, seat, WON_AT_SHOWDOWN_PERCENT).orElseThrow());
        }
        assertEquals(820, view(session).getPlayers().get(2).getChipStack());
        assertEquals(820, view(session).getPlayers().get(4).getChipStack());
        assertEquals(100, rateAtSeat(session, 3, PREFLOP_RAISE_PERCENT).orElseThrow());
        assertEquals(3, rateAtSeat(session, 1, AGGRESSION_FACTOR).orElseThrow());
        assertEquals(75, rateAtSeat(session, 1, AGGRESSION_FREQUENCY_PERCENT).orElseThrow());
        assertEquals(0, rateAtSeat(session, 2, WENT_TO_SHOWDOWN_PERCENT).orElseThrow());
        assertTrue(rateAtSeat(session, 2, WON_AT_SHOWDOWN_PERCENT).isEmpty());
        assertEquals(1, stats(session, 0).getHandsPlayed());
        session.nextHand();
        assertEquals(1, stats(session, 0).getHandsPlayed());
        assertEquals(6000, view(session).getPot() + view(session).getPlayers().stream()
                .mapToLong(p -> p.getChipStack()).sum());
    }

    @Test
    void actualThreeBetAndContinuationBetHistoryFeedExistingStatistics() {
        SetupSession session = started();
        act(session, ActionType.RAISE, 40); // seat3 opens
        act(session, ActionType.RAISE, 80); // seat4 three-bets
        while (view(session).getPhase() == GamePhase.PREFLOP) respond(session);
        assertEquals(480, view(session).getPot());
        for (int i = 0; i < 3; i++) act(session, ActionType.CHECK, 0);
        act(session, ActionType.BET, 40); // final aggressor seat4
        act(session, ActionType.FOLD, 0); // seat5 faces actual c-bet
        for (int i = 0; i < 4; i++) act(session, ActionType.CALL, 0);
        while (session.getResult().isEmpty()) act(session, ActionType.CHECK, 0);
        assertEquals(680, view(session).getPot());
        session.settleHand();
        assertEquals(100, rateAtSeat(session, 4, THREE_BET_PERCENT).orElseThrow());
        assertEquals(100, rateAtSeat(session, 4, FLOP_CONTINUATION_BET_PERCENT).orElseThrow());
        assertEquals(100,
                rateAtSeat(session, 5, FOLD_TO_FLOP_CONTINUATION_BET_PERCENT).orElseThrow());
        assertEquals(0,
                rateAtSeat(session, 0, FOLD_TO_FLOP_CONTINUATION_BET_PERCENT).orElseThrow());
    }

    private static SetupSession started() {
        Random dealer = new Random() {
            private static final long serialVersionUID = 1L;
            @Override public int nextInt(int bound) {
                return 0;
            }
        };
        Random deck = new Random() {
            private static final long serialVersionUID = 1L;
            @Override public int nextInt(int bound) {
                return bound - 1;
            }
        };
        SetupSession session =
                FundedTableFixture.session(new GameConfig(), dealer, deck);
        FundedTableFixture.open(session, 6);
        return session;
    }

    private static StatisticsView stats(SetupSession session, int seat) {
        return session.getStatistics().get(view(session).getPlayers().get(seat).getId());
    }

    private static OptionalDouble rateAtSeat(SetupSession session, int seat, String metricKey) {
        int column = StatisticsView.METRICS.indexOf(metricKey);
        assertTrue(column >= 0, "Unknown statistics metric " + metricKey);
        return stats(session, seat).getRates().get(column);
    }

    private static SetupView view(SetupSession session) {
        return session.getView().orElseThrow();
    }

    private static void respond(SetupSession session) {
        act(session, session.getAvailableActions().contains(ActionType.CALL)
                ? ActionType.CALL : ActionType.CHECK, 0);
    }

    private static void act(SetupSession session, ActionType type, long target) {
        SetupView before = view(session);
        String id = before.getPlayers().get(before.getCurrentActorSeat()).getId();
        session.submitAction(type == ActionType.BET || type == ActionType.RAISE
                ? new ActionRequest(id, type, target) : new ActionRequest(id, type));
        assertEquals(6000, view(session).getPot() + view(session).getPlayers().stream()
                .mapToLong(p -> p.getChipStack()).sum());
        assertTrue(view(session).getHoleCards().isEmpty());
    }
}
