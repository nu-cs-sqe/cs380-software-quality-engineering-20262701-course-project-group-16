package domain.model;

import org.junit.jupiter.api.Tag;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class OptionalGameStateTest {
    @Tag("unit")
    @Test
    void ncC01CreatesTheActingSnapshotWithExplicitPresence() {
        GameState before = FoundationFixtures.fixture().build();
        GameState after = copy(before, before.getCurrentActorId());
        assertEquals(Optional.of("p3"), after.getCurrentActorId());
        assertEquals(3, after.getCurrentActorSeat().orElseThrow());
        assertEquals(before.getPlayers(), after.getPlayers());
        assertEquals(before.getTotalChips(), after.getTotalChips());
        assertTrue(after.getBettingHistory().getFinalPreflopAggressorId().isEmpty());
    }
    @Tag("unit")
    @Test
    void ncC02CreatesAClosedSnapshotWithExplicitActorAbsence() {
        FoundationFixtures.Fixture fixture = FoundationFixtures.fixture();
        fixture.betting = new BettingProgress(0, 20, Set.of(), Set.of());
        HandContext hand = new HandContext(fixture.config, fixture.hand, fixture.positions);
        List<PlayerState> players = fixture.players;
        BoardState board = new BoardState(fixture.community, fixture.deck);
        RoundState closedRound = new RoundState(fixture.phase, Optional.empty(), fixture.betting);
        GameState after = new GameState(hand, players, board, closedRound,
                new BettingHistory());

        assertTrue(after.getCurrentActorId().isEmpty());
        assertTrue(after.getCurrentActorSeat().isEmpty());
        assertEquals(6000, after.getTotalChips());
    }
    @Tag("unit")
    @Test
    void ncC03PreservesExplicitEngineHistory() {
        GameState before = FoundationFixtures.fixture().build();
        BettingHistory history = new BettingHistory();
        HandContext hand = new HandContext(before.getConfig(), before.getHandId(),
                before.getPositions());
        List<PlayerState> players = before.getPlayerStates();
        BoardState board = new BoardState(before.getCommunityCards(), before.getRemainingDeck());
        RoundState round = new RoundState(before.getPhase(), before.getCurrentActorId(),
                before.getBettingProgress());
        GameState after = new GameState(hand, players, board, round, history);

        assertSame(history, after.getBettingHistory());
        assertEquals(before.getCurrentActorId(), after.getCurrentActorId());
    }
    @Tag("integration")
    @Test
    void ncC05RejectsAnUnknownPresentActor() {
        FoundationFixtures.Fixture table = FoundationFixtures.fixture();
        table.actor = Optional.of("unknown");
        table.betting = new BettingProgress(0, 20, Set.of("unknown"), Set.of());
        assertThrows(IllegalArgumentException.class, table::build);
    }
    @Tag("unit")
    @Test
    void ncC06DoesNotLosePendingDecisionValidation() {
        BettingProgress bets = new BettingProgress(0, 20, Set.of("p3"), Set.of());
        assertThrows(IllegalArgumentException.class,
                () -> new RoundState(GamePhase.SETUP, Optional.empty(), bets));
    }
    private static GameState copy(GameState state, Optional<String> actor) {
        HandContext hand = new HandContext(state.getConfig(), state.getHandId(),
                state.getPositions());
        List<PlayerState> players = state.getPlayerStates();
        BoardState board = new BoardState(state.getCommunityCards(), state.getRemainingDeck());
        RoundState round = new RoundState(state.getPhase(), actor, state.getBettingProgress());

        return new GameState(hand, players, board, round, new BettingHistory());
    }
}
