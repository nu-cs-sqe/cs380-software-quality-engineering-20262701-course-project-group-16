package domain.model;

import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class OptionalGameStateTest {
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
    @Test
    void ncC02CreatesAClosedSnapshotWithExplicitActorAbsence() {
        FoundationFixtures.Fixture fixture = FoundationFixtures.fixture();
        fixture.betting = new BettingProgress(0, 20, Set.of(), Set.of());
        GameState after = new GameState(
                new HandContext(fixture.config, fixture.hand, fixture.positions),
                fixture.players,
                new BoardState(fixture.community, fixture.deck),
                new RoundState(fixture.phase, Optional.empty(), fixture.betting),
                new BettingHistory());
        assertTrue(after.getCurrentActorId().isEmpty());
        assertTrue(after.getCurrentActorSeat().isEmpty());
        assertEquals(6000, after.getTotalChips());
    }
    @Test
    void ncC03PreservesExplicitEngineHistory() {
        GameState before = FoundationFixtures.fixture().build();
        BettingHistory history = new BettingHistory();
        GameState after = new GameState(
                new HandContext(before.getConfig(), before.getHandId(), before.getPositions()),
                before.getPlayerStates(),
                new BoardState(before.getCommunityCards(), before.getRemainingDeck()),
                new RoundState(before.getPhase(), before.getCurrentActorId(),
                        before.getBettingProgress()),
                history);
        assertSame(history, after.getBettingHistory());
        assertEquals(before.getCurrentActorId(), after.getCurrentActorId());
    }
    @Test
    void ncC05RejectsAnUnknownPresentActor() {
        GameState before = FoundationFixtures.fixture().build();
        assertThrows(IllegalArgumentException.class, () -> copy(before, Optional.of("unknown")));
    }
    @Test
    void ncC06DoesNotLosePendingDecisionValidation() {
        GameState before = FoundationFixtures.fixture().build();
        assertThrows(IllegalArgumentException.class, () -> copy(before, Optional.empty()));
    }
    private static GameState copy(GameState state, Optional<String> actor) {
        return new GameState(
                new HandContext(state.getConfig(), state.getHandId(), state.getPositions()),
                state.getPlayerStates(),
                new BoardState(state.getCommunityCards(), state.getRemainingDeck()),
                new RoundState(state.getPhase(), actor, state.getBettingProgress()),
                new BettingHistory());
    }
}
