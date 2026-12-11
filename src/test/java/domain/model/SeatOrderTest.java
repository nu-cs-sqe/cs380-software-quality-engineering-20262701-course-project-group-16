package domain.model;

import org.junit.jupiter.api.Tag;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;

@Tag("unit")
class SeatOrderTest {
    private static List<PlayerState> table(int... occupied) {
        Set<Integer> live = new HashSet<>();
        for (int seat : occupied) {
            live.add(seat);
        }
        List<PlayerState> players = new ArrayList<>();
        for (int seat = 0; seat < 6; seat++) {
            boolean remains = live.contains(seat);
            long stack = remains ? 1000 : 0;
            Player player = new Player("p" + seat, seat, PlayerType.HUMAN, stack);
            PlayerStatus status = remains ? PlayerStatus.ACTIVE : PlayerStatus.ELIMINATED;
            PlayerState uncommitted = new PlayerState(player, status, List.of(), 0, 0);
            players.add(uncommitted);
        }
        return players;
    }

    private static PlayerState folded(int seat) {
        return new PlayerState(new Player("p" + seat, seat, PlayerType.HUMAN, 1000),
                PlayerStatus.FOLDED, List.of(), 0, 0);
    }

    private static PlayerState allIn(int seat) {
        return new PlayerState(new Player("p" + seat, seat, PlayerType.HUMAN, 0),
                PlayerStatus.ALL_IN, List.of(), 1000, 1000);
    }

    @Test
    void SO_01() {
        SeatOrder order = new SeatOrder(table(0, 1, 2, 3, 4, 5));
        HandPositions positions = order.positionsFor(0);

        assertEquals(0, positions.getDealerSeat());
        assertEquals(1, positions.getSmallBlindSeat());
        assertEquals(2, positions.getBigBlindSeat());
        assertEquals(3, order.firstPreflopActor(0).orElseThrow());
        assertEquals(1, order.firstPostflopActor(0).orElseThrow());
    }

    @Test
    void SO_02() {
        SeatOrder order = new SeatOrder(table(0, 1, 2, 3, 4, 5));
        HandPositions positions = order.positionsFor(1);

        assertEquals(1, positions.getDealerSeat());
        assertEquals(2, positions.getSmallBlindSeat());
        assertEquals(3, positions.getBigBlindSeat());
        assertEquals(4, order.firstPreflopActor(1).orElseThrow());
        assertEquals(2, order.firstPostflopActor(1).orElseThrow());
    }

    @Test
    void SO_03() {
        SeatOrder order = new SeatOrder(table(0, 1, 2, 3, 4, 5));
        HandPositions positions = order.positionsFor(2);

        assertEquals(2, positions.getDealerSeat());
        assertEquals(3, positions.getSmallBlindSeat());
        assertEquals(4, positions.getBigBlindSeat());
        assertEquals(5, order.firstPreflopActor(2).orElseThrow());
        assertEquals(3, order.firstPostflopActor(2).orElseThrow());
    }

    @Test
    void SO_04() {
        SeatOrder order = new SeatOrder(table(0, 1, 2, 3, 4, 5));
        HandPositions positions = order.positionsFor(3);

        assertEquals(3, positions.getDealerSeat());
        assertEquals(4, positions.getSmallBlindSeat());
        assertEquals(5, positions.getBigBlindSeat());
        assertEquals(0, order.firstPreflopActor(3).orElseThrow());
        assertEquals(4, order.firstPostflopActor(3).orElseThrow());
    }

    @Test
    void SO_05() {
        SeatOrder order = new SeatOrder(table(0, 1, 2, 3, 4, 5));
        HandPositions positions = order.positionsFor(4);

        assertEquals(4, positions.getDealerSeat());
        assertEquals(5, positions.getSmallBlindSeat());
        assertEquals(0, positions.getBigBlindSeat());
        assertEquals(1, order.firstPreflopActor(4).orElseThrow());
        assertEquals(5, order.firstPostflopActor(4).orElseThrow());
    }

    @Test
    void SO_06() {
        SeatOrder order = new SeatOrder(table(0, 1, 2, 3, 4, 5));
        HandPositions positions = order.positionsFor(5);

        assertEquals(5, positions.getDealerSeat());
        assertEquals(0, positions.getSmallBlindSeat());
        assertEquals(1, positions.getBigBlindSeat());
        assertEquals(2, order.firstPreflopActor(5).orElseThrow());
        assertEquals(0, order.firstPostflopActor(5).orElseThrow());
    }

    @Test
    void SO_07() {
        SeatOrder order = new SeatOrder(table(0, 4));
        HandPositions positions = order.positionsFor(0);

        assertEquals(0, positions.getSmallBlindSeat());
        assertEquals(4, positions.getBigBlindSeat());
        assertEquals(0, order.firstPreflopActor(0).orElseThrow());
        assertEquals(4, order.firstPostflopActor(0).orElseThrow());
    }

    @Test
    void SO_08() {
        SeatOrder order = new SeatOrder(table(0, 4));
        HandPositions positions = order.positionsFor(4);

        assertEquals(4, positions.getSmallBlindSeat());
        assertEquals(0, positions.getBigBlindSeat());
        assertEquals(4, order.firstPreflopActor(4).orElseThrow());
        assertEquals(0, order.firstPostflopActor(4).orElseThrow());
    }

    @Test
    void SO_09() {
        SeatOrder order = new SeatOrder(table(0, 2, 5));
        HandPositions positions = order.positionsFor(5);

        assertEquals(0, positions.getSmallBlindSeat());
        assertEquals(2, positions.getBigBlindSeat());
        assertEquals(5, order.firstPreflopActor(5).orElseThrow());
        assertEquals(0, order.firstPostflopActor(5).orElseThrow());
    }

    @Test
    void SO_10() {
        assertEquals(2, new SeatOrder(table(2, 5)).nextDealerAfter(0).orElseThrow());
    }

    @Test
    void SO_11() {
        assertEquals(0, new SeatOrder(table(0, 2, 5)).nextDealerAfter(5).orElseThrow());
    }

    @Test
    void SO_12() {
        List<PlayerState> players = table(0, 1, 2, 3, 4, 5);
        players.set(1, folded(1));
        players.set(2, allIn(2));
        SeatOrder order = new SeatOrder(players);

        assertEquals(3, order.nextActorAfter(0).orElseThrow());
        assertEquals(3, order.firstPostflopActor(0).orElseThrow());
    }

    @Test
    void SO_13() {
        List<PlayerState> players = table(0, 1, 2, 3, 4, 5);
        players.set(3, allIn(3));
        players.set(4, folded(4));
        assertEquals(5, new SeatOrder(players).firstPreflopActor(0).orElseThrow());
    }

    @Test
    void SO_14() {
        List<PlayerState> players = table(0, 4);
        players.set(0, allIn(0));
        players.set(4, allIn(4));
        SeatOrder order = new SeatOrder(players);

        assertTrue(order.nextActorAfter(0).isEmpty());
        assertTrue(order.firstPreflopActor(0).isEmpty());
        assertTrue(order.firstPostflopActor(0).isEmpty());
    }

    @Test
    void SO_15() {
        SeatOrder order = new SeatOrder(table());

        assertTrue(order.nextDealerAfter(0).isEmpty());
        assertTrue(order.nextActorAfter(0).isEmpty());
    }

    @Test
    void SO_16() {
        SeatOrder order = new SeatOrder(table(0));
        assertThrows(IllegalStateException.class, () -> order.positionsFor(0));
        assertThrows(IllegalStateException.class, () -> order.firstPreflopActor(0));
        assertThrows(IllegalStateException.class, () -> order.firstPostflopActor(0));
    }

    @Test
    void SO_17() {
        assertThrows(IllegalArgumentException.class,
                () -> new SeatOrder(table(2, 5)).positionsFor(0));
    }

    @Test
    void SO_18() {
        assertThrows(IllegalArgumentException.class,
                () -> new SeatOrder(table(0, 1, 2, 3, 4, 5)).positionsFor(-1));
    }

    @Test
    void SO_19() {
        assertThrows(IllegalArgumentException.class,
                () -> new SeatOrder(table(0, 1, 2, 3, 4, 5)).positionsFor(6));
    }

    @Test
    void SO_20() {
        assertThrows(IllegalArgumentException.class,
                () -> new SeatOrder(table(0, 1, 2, 3, 4, 5)).nextDealerAfter(-1));
    }

    @Test
    void SO_21() {
        assertThrows(IllegalArgumentException.class,
                () -> new SeatOrder(table(0, 1, 2, 3, 4, 5)).nextDealerAfter(6));
    }

    @Test
    void SO_22() {
        assertThrows(IllegalArgumentException.class,
                () -> new SeatOrder(table(0, 1, 2, 3, 4, 5)).nextActorAfter(-1));
    }

    @Test
    void SO_23() {
        assertThrows(IllegalArgumentException.class,
                () -> new SeatOrder(table(0, 1, 2, 3, 4, 5)).nextActorAfter(6));
    }

    @Test
    void SO_24() {
        assertThrows(IllegalArgumentException.class,
                () -> new SeatOrder(table(0, 1, 2, 3, 4, 5)).firstPreflopActor(-1));
    }

    @Test
    void SO_25() {
        assertThrows(IllegalArgumentException.class,
                () -> new SeatOrder(table(0, 1, 2, 3, 4, 5)).firstPreflopActor(6));
    }

    @Test
    void SO_26() {
        assertThrows(IllegalArgumentException.class,
                () -> new SeatOrder(table(0, 1, 2, 3, 4, 5)).firstPostflopActor(-1));
    }

    @Test
    void SO_27() {
        assertThrows(IllegalArgumentException.class,
                () -> new SeatOrder(table(0, 1, 2, 3, 4, 5)).firstPostflopActor(6));
    }

    @Test
    void SO_29() {
        assertThrows(IllegalArgumentException.class, () -> {
            new SeatOrder(table(0, 1, 2, 3, 4).subList(0, 5));
        });
    }

    @Test
    void SO_30() {
        assertThrows(IllegalArgumentException.class, () -> {
            List<PlayerState> players = table(0, 1, 2, 3, 4, 5);
            players.add(players.get(0));
            new SeatOrder(players);
        });
    }

    @Test
    void SO_32() {
        List<PlayerState> players = table(0, 1, 2, 3, 4, 5);
        Player secondPlayer = new Player("p1", 0, PlayerType.HUMAN, 1000);
        players.set(1, new PlayerState(secondPlayer, PlayerStatus.ACTIVE, List.of(), 0, 0));

        assertThrows(IllegalArgumentException.class, () -> new SeatOrder(players));
    }

    @Test
    void SO_33() {
        assertThrows(IllegalArgumentException.class, () -> {
            List<PlayerState> players = table(0, 1, 2, 3, 4, 5);
            Player duplicateId = new Player("p0", 1, PlayerType.HUMAN, 1000);
            PlayerState secondSeat = new PlayerState(
                    duplicateId, PlayerStatus.ACTIVE, List.of(), 0, 0);
            players.set(1, secondSeat);

            new SeatOrder(players);
        });
    }

    @Test
    void SO_34() {
        List<PlayerState> players = table(0, 2, 5);
        Collections.reverse(players);
        SeatOrder order = new SeatOrder(players);
        players.clear();

        assertEquals(0, order.positionsFor(5).getSmallBlindSeat());
        assertEquals(2, order.nextDealerAfter(0).orElseThrow());
    }

}
