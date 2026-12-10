package domain.model;

import org.junit.jupiter.api.Tag;
import static domain.model.FoundationFixtures.opening;

import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

/** Engine departure transitions from explicit betting snapshots. */
class DepartureBettingTest {
    private final BettingEngine engine = new BettingEngine();

    @Tag("integration")
    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 4, 5})
    void db01OutOfTurnDeparturePreservesTheActorCardsAndChipOwnership(int seat) {
        GameState before = opening().build();
        String quitter = before.getPlayers().get(seat).getId();
        BettingResult result = engine.foldDepartingPlayer(before, quitter);
        GameState after = result.getState();
        assertEquals(PlayerStatus.FOLDED, after.getPlayerStates().get(seat).getStatus());
        assertEquals(before.getCurrentActorId(), after.getCurrentActorId());
        assertPlayerOwnership(before, after);
        assertEquals(before.getRemainingDeck(), after.getRemainingDeck());
        assertEquals(before.getCommunityCards(), after.getCommunityCards());
        assertEquals(before.getPlayerStates().get(seat).getHoleCards(),
                after.getPlayerStates().get(seat).getHoleCards());
        assertEquals(before.getCommittedChips(seat), after.getCommittedChips(seat));
        assertEquals(before.getCurrentBet(), after.getCurrentBet());
        assertEquals(before.getLastFullRaiseSize(), after.getLastFullRaiseSize());
        assertFalse(after.getBettingProgress().getPlayersToAct().contains(quitter));
        assertFalse(after.getBettingProgress().getPlayersAllowedToRaise().contains(quitter));
        assertEquals(ResolvedActionType.FOLD, result.getAcceptedAction().getType());
        assertEquals(quitter, result.getAcceptedAction().getPlayerId());
        assertEquals(0, result.getAcceptedAction().getChipsAdded());
        assertEquals(before.getPlayerStates().get(seat).getRoundContribution(),
                result.getAcceptedAction().getRoundContributionAfter());
        assertFalse(result.getAcceptedAction().becameAllIn());
        assertEquals(PlayerStatus.ACTIVE, before.getPlayerStates().get(seat).getStatus());
        assertEquals(6000, after.getTotalChips());
    }

    @Tag("integration")
    @Test
    void db02CurrentDepartureAdvancesToTheNextPendingPlayer() {
        GameState before = opening().build();
        BettingResult result = engine.foldDepartingPlayer(before,
                before.getCurrentActorId().orElseThrow());
        assertEquals(4, result.getState().getCurrentActorSeat().orElseThrow());
    }

    @Tag("unit")
    @ParameterizedTest
    @ValueSource(strings = {"", " ", "unknown"})
    void db03UnknownDepartureIsRejected(String player) {
        GameState before = opening().build();
        assertThrows(IllegalArgumentException.class,
                () -> engine.foldDepartingPlayer(before, player));
        assertEquals(3, before.getCurrentActorSeat().orElseThrow());
        assertEquals(30, before.getPot());
    }

    @Tag("unit")
    @Test
    void db04AnAllInPlayerCannotBeFoldedByDeparture() {
        GameState before = allInBigBlind();
        assertEquals(PlayerStatus.ALL_IN, before.getPlayerStates().get(2).getStatus());
        assertThrows(IllegalArgumentException.class,
                () -> engine.foldDepartingPlayer(before, before.getPlayers().get(2).getId()));
        assertEquals(PlayerStatus.ALL_IN, before.getPlayerStates().get(2).getStatus());
    }

    @Tag("integration")
    @Test
    void db05AnAlreadyFoldedPlayerCannotFoldAgain() {
        GameState before = opening().build();
        String quitter = before.getCurrentActorId().orElseThrow();
        GameState folded = engine.apply(before,
                new ActionRequest(quitter, ActionType.FOLD)).getState();
        assertThrows(IllegalArgumentException.class,
                () -> engine.foldDepartingPlayer(folded, quitter));
    }

    @Tag("integration")
    @Test
    void db06DepartureRequiresADealtBettingStreet() {
        GameState setup = FoundationFixtures.fixture().build();
        assertThrows(UnsupportedOperationException.class,
                () -> engine.foldDepartingPlayer(setup, setup.getPlayers().get(3).getId()));
    }

    @Tag("integration")
    @Test
    void db07TheLastParticipantCannotFoldAnAlreadyUncontestedHand() {
        GameState hand = opening().build();
        for (int index = 0; index < 5; index++) {
            hand = engine.apply(hand, new ActionRequest(
                    hand.getCurrentActorId().orElseThrow(), ActionType.FOLD)).getState();
        }
        GameState uncontested = hand;
        assertTrue(uncontested.getCurrentActorId().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> engine.foldDepartingPlayer(
                uncontested, uncontested.getPlayers().get(2).getId()));
    }

    @Tag("integration")
    @Test
    void db08DepartureAfterRoundClosurePreservesExplicitActorAbsence() {
        GameState hand = opening().build();
        for (int index = 0; index < 5; index++) {
            hand = engine.apply(hand, new ActionRequest(
                    hand.getCurrentActorId().orElseThrow(), ActionType.CALL)).getState();
        }
        hand = engine.apply(hand, new ActionRequest(
                hand.getCurrentActorId().orElseThrow(), ActionType.CHECK)).getState();
        String quitter = hand.getPlayers().get(0).getId();
        GameState after = engine.foldDepartingPlayer(hand, quitter).getState();
        assertTrue(after.getCurrentActorId().isEmpty());
        assertTrue(after.getBettingProgress().getPlayersToAct().isEmpty());
        assertTrue(after.getBettingProgress().getLastDecisionTargets().containsKey(
                after.getPlayers().get(1).getId()));
        assertFalse(after.getBettingProgress().getLastDecisionTargets().containsKey(quitter));
        assertEquals(120, after.getPot());
        assertEquals(PlayerStatus.FOLDED, after.getPlayerStates().get(0).getStatus());
    }

    @Tag("integration")
    @Test
    void loneBigBlindOwesNothingWhenTheOnlyRaiserLeaves() {
        GameState before = opening().build();
        String raiser = before.getCurrentActorId().orElseThrow();
        GameState hand = engine.apply(before, new ActionRequest(raiser, ActionType.RAISE, 80))
                .getState();
        String bigBlind = hand.getPlayers().get(hand.getBigBlindSeat()).getId();
        while (!hand.getCurrentActorId().orElseThrow().equals(bigBlind)) {
            String actor = hand.getCurrentActorId().orElseThrow();
            hand = engine.apply(hand, new ActionRequest(actor, ActionType.FOLD)).getState();
        }

        GameState after = engine.foldDepartingPlayer(hand, raiser).getState();

        assertEquals(80, after.getCurrentBet());
        assertEquals(hand.getPot(), after.getPot());
        assertTrue(after.getCurrentActorId().isEmpty());
        assertTrue(after.getBettingProgress().getPlayersToAct().isEmpty());
        assertTrue(after.getBettingProgress().getPlayersAllowedToRaise().isEmpty());
    }

    @Tag("integration")
    @Test
    void matchedCallerAdvancesWhenTheHigherRaiserLeavesAnAllInOpponent() {
        GameState called = engine.apply(allInBigBlind(),
                new ActionRequest("p3", ActionType.CALL)).getState();
        GameState raised = engine.apply(called,
                new ActionRequest("p4", ActionType.RAISE, 100)).getState();
        GameState before = foldUntilActor(raised, "p3");
        GameState after = engine.foldDepartingPlayer(before, "p4").getState();

        assertTrue(after.getCurrentActorId().isEmpty());
        assertEquals(150, after.getPot());
        GameState flop = engine.advanceStreet(after);
        assertEquals(GamePhase.FLOP, flop.getPhase());
        assertTrue(flop.getCurrentActorId().isEmpty());
        assertEquals(100, flop.getCommittedChips(4));
        assertEquals(6000, flop.getTotalChips());
    }

    @Tag("integration")
    @Test
    void loneSmallBlindCallsOnlyTheLiveAllInAfterTheHigherRaiserLeaves() {
        GameState raised = engine.apply(allInBigBlind(),
                new ActionRequest("p3", ActionType.RAISE, 100)).getState();
        GameState before = foldUntilActor(raised, "p1");
        GameState after = engine.foldDepartingPlayer(before, "p3").getState();

        assertEquals(10, engine.getLegalActions(after).getCallCost());
        BettingResult call = engine.apply(after, new ActionRequest("p1", ActionType.CALL));
        assertEquals(10, call.getAcceptedAction().getChipsAdded());
        assertEquals(20, call.getState().getCommittedChips(1));
        assertEquals(100, call.getState().getCommittedChips(3));
        assertTrue(call.getState().getCurrentActorId().isEmpty());
        assertEquals(GamePhase.FLOP, engine.advanceStreet(call.getState()).getPhase());
    }

    private GameState foldUntilActor(GameState hand, String nextActor) {
        while (!hand.getCurrentActorId().orElseThrow().equals(nextActor)) {
            String actor = hand.getCurrentActorId().orElseThrow();
            hand = engine.apply(hand, new ActionRequest(actor, ActionType.FOLD)).getState();
        }
        return hand;
    }

    private static GameState allInBigBlind() {
        FoundationFixtures.Fixture fixture = opening();
        fixture.player(2, 0, PlayerStatus.ALL_IN, 20, 20);
        fixture.player(0, 1980, PlayerStatus.ACTIVE, 0, 0);
        Set<String> active = Set.of("p0", "p1", "p3", "p4", "p5");
        fixture.betting = new BettingProgress(20, 20, active, active);
        return fixture.build();
    }

    private static void assertPlayerOwnership(GameState before, GameState after) {
        for (int seat = 0; seat < before.getPlayers().size(); seat++) {
            Player original = before.getPlayers().get(seat);
            Player next = after.getPlayers().get(seat);
            assertEquals(original.getId(), next.getId());
            assertEquals(original.getSeat(), next.getSeat());
            assertEquals(original.getType(), next.getType());
            assertEquals(original.getChipStack(), next.getChipStack());
            assertEquals(before.getCommittedChips(seat), after.getCommittedChips(seat));
        }
    }

}
