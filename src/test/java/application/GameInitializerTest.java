package application;

import domain.model.BettingHistory;
import domain.model.BoardState;
import domain.model.HandContext;
import domain.model.BettingProgress;
import domain.model.GameConfig;
import domain.model.GamePhase;
import domain.model.GameState;
import domain.model.HandPositions;
import domain.model.Player;
import domain.model.PlayerState;
import domain.model.PlayerStatus;
import domain.model.PlayerType;
import domain.model.RoundState;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import static org.junit.jupiter.api.Assertions.*;

/** Isolates orchestration from setup, randomness and card dealing. */
@Tag("unit")
class GameInitializerTest {
    @ParameterizedTest
    @MethodSource("openingSeats")
    void preparingSeatsLeavesCardsUndealtUntilTheFundedTableIsReady(
            Set<Integer> expectedHumanSeats) {
        GameState table = table("table");
        GameState funded = table("funded");
        GameState result = table("result");
        AtomicInteger setupCalls = new AtomicInteger();
        AtomicInteger dealCalls = new AtomicInteger();
        GameInitializer initializer = new GameInitializer(requestedHumanSeats -> {
            assertEquals(expectedHumanSeats, requestedHumanSeats);
            setupCalls.incrementAndGet();
            return table;
        }, created -> {
            assertSame(funded, created);
            dealCalls.incrementAndGet();
            return result;
        });

        assertSame(table, initializer.prepareTable(expectedHumanSeats));
        assertEquals(1, setupCalls.get());
        assertEquals(0, dealCalls.get());
        assertSame(result, initializer.deal(funded));
        assertEquals(1, dealCalls.get());
    }

    private static Stream<Arguments> openingSeats() {
        return Stream.of(Arguments.of(Set.of(0)), Arguments.of(Set.of(0, 5)),
                Arguments.of(Set.of(0, 1, 2, 3, 4)),
                Arguments.of(Set.of(0, 1, 2, 3, 4, 5)));
    }

    @Test
    void setupRejectionStopsBeforeDealing() {
        IllegalArgumentException invalidSeat = new IllegalArgumentException("Invalid seat");
        GameInitializer initializer = new GameInitializer(seats -> {
            throw invalidSeat;
        }, created -> {
            throw new AssertionError("Rejected setup must not deal cards");
        });

        assertSame(invalidSeat, assertThrows(IllegalArgumentException.class,
                () -> initializer.prepareTable(Set.of(-1))));
    }

    @Test
    void eachSeatSelectionProducesANewTable() {
        GameState first = table("first");
        GameState second = table("second");
        List<GameState> tables = List.of(first, second);
        AtomicInteger calls = new AtomicInteger();
        GameInitializer initializer = new GameInitializer(
                seats -> tables.get(calls.getAndIncrement()), created -> created);

        assertSame(first, initializer.prepareTable(Set.of(0)));
        assertSame(second, initializer.prepareTable(Set.of(0, 1, 2, 3, 4, 5)));
        assertEquals(2, calls.get());
    }

    @Test
    void dealingFailureIsReportedToTheCaller() {
        GameState table = table("table");
        IllegalStateException failure = new IllegalStateException("Cannot deal");
        GameInitializer initializer = new GameInitializer(seats -> table, created -> {
            throw failure;
        });

        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> initializer.deal(table));
        assertSame(failure, thrown);
    }

    // Supplies immutable table states without running a real dealer or shuffling.
    private static GameState table(String id) {
        List<PlayerState> players = new ArrayList<>();
        for (int seat = 0; seat < 6; seat++) {
            Player player = new Player(id + seat, seat, PlayerType.HUMAN, 1000);
            players.add(new PlayerState(player, PlayerStatus.ACTIVE, List.of(), 0, 0));
        }
        return new GameState(
                new HandContext(new GameConfig(), id, new HandPositions(0, 1, 2)),
                players,
                new BoardState(List.of(), List.of()),
                new RoundState(GamePhase.SETUP, java.util.Optional.of(id + "0"),
                        new BettingProgress(0, 20, Set.of(id + "0"), Set.of(id + "0"))),
                new BettingHistory());
    }
}
