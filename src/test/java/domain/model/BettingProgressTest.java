package domain.model;

import org.junit.jupiter.api.Tag;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;

@Tag("unit")
class BettingProgressTest {

    @Test
    void BP_01() {
        BettingProgress b = new BettingProgress(20, 20, Set.of("p1"), Set.of("p1", "p2"));
        assertEquals(20, b.getCurrentBet());
        assertEquals(20, b.getLastFullRaiseSize());
        assertEquals(Set.of("p1"), b.getPlayersToAct());
        assertEquals(Set.of("p1", "p2"), b.getPlayersAllowedToRaise());
    }

    @Test
    void BP_02() {
        BettingProgress b = new BettingProgress(0, 1, Set.of(), Set.of());
        assertEquals(0, b.getCurrentBet());
        assertTrue(b.getPlayersToAct().isEmpty());
        assertTrue(b.getPlayersAllowedToRaise().isEmpty());
    }

    @Test
    void BP_03() {
        assertThrows(IllegalArgumentException.class,
                () -> new BettingProgress(-1, 20, Set.of(), Set.of()));
    }

    @Test
    void BP_04() {
        assertThrows(IllegalArgumentException.class,
                () -> new BettingProgress(20, -1, Set.of(), Set.of()));
    }

    @Test
    void BP_05() {
        assertThrows(IllegalArgumentException.class,
                () -> new BettingProgress(20, 0, Set.of(), Set.of()));
    }

    @Test
    void BP_06() {
        BettingProgress b = new BettingProgress(Long.MAX_VALUE, Long.MAX_VALUE, Set.of(), Set.of());
        assertEquals(Long.MAX_VALUE, b.getCurrentBet());
        assertEquals(Long.MAX_VALUE, b.getLastFullRaiseSize());
    }

    @Test
    void BP_09() {
        assertThrows(IllegalArgumentException.class,
                () -> new BettingProgress(20, 20, Set.of(""), Set.of()));
    }

    @Test
    void BP_10() {
        assertThrows(IllegalArgumentException.class,
                () -> new BettingProgress(20, 20, Set.of(" "), Set.of()));
    }

    @Test
    void BP_13() {
        assertThrows(IllegalArgumentException.class,
                () -> new BettingProgress(20, 20, Set.of(), Set.of("")));
    }

    @Test
    void BP_14() {
        assertThrows(IllegalArgumentException.class,
                () -> new BettingProgress(20, 20, Set.of(), Set.of(" ")));
    }

    @Test
    void BP_15() {
        Set<String> pending = new HashSet<>(Set.of("p"));
        Set<String> allowedToRaise = new HashSet<>(Set.of("p"));
        BettingProgress progress = new BettingProgress(20, 20, pending, allowedToRaise);

        pending.clear();
        allowedToRaise.clear();

        assertEquals(Set.of("p"), progress.getPlayersToAct());
        assertEquals(Set.of("p"), progress.getPlayersAllowedToRaise());
    }

    @Test
    void BP_16() {
        BettingProgress b = new BettingProgress(20, 20, Set.of("p"), Set.of("p"));
        assertThrows(UnsupportedOperationException.class, () -> b.getPlayersToAct().clear());
        assertThrows(UnsupportedOperationException.class,
                () -> b.getPlayersAllowedToRaise().clear());
    }

}
