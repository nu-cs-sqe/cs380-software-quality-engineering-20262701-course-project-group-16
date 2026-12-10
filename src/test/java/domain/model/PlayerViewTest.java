package domain.model;

import org.junit.jupiter.api.Tag;
import static org.junit.jupiter.api.Assertions.*;
import java.util.List;
import org.junit.jupiter.api.Test;

@Tag("unit")
class PlayerViewTest {

    @Test
    void PV_01() {
        PlayerState player = seat(1, 10);
        PlayerView playerView = new PlayerView(player, "p1");

        assertEquals("p1", playerView.getId());
        assertEquals(1, playerView.getSeat());
        assertEquals(PlayerType.HUMAN, playerView.getType());
        assertEquals(990, playerView.getChipStack());
        assertEquals(PlayerStatus.ACTIVE, playerView.getStatus());
        assertEquals(10, playerView.getRoundContribution());
        assertEquals(10, playerView.getHandContribution());
        assertEquals(2, playerView.getHoleCards().size());
    }

    @Test
    void PV_02() {
        PlayerState player = seat(0, 0);
        PlayerView playerView = new PlayerView(player, "p0");

        assertThrows(UnsupportedOperationException.class, () -> playerView.getHoleCards().clear());
    }

    @Test
    void PV_03() {
        PlayerState player = seat(5, 0);
        PlayerView playerView = new PlayerView(player, "p0");

        assertEquals(5, playerView.getSeat());
        assertEquals(1000, playerView.getChipStack());
        assertTrue(playerView.getHoleCards().isEmpty());
    }

    private static PlayerState seat(int number, long contribution) {
        Player player = new Player("p" + number, number, PlayerType.HUMAN, 1000 - contribution);
        List<Card> cards = PokerTestCards.cards("AC 2H");
        return new PlayerState(player, PlayerStatus.ACTIVE, cards, contribution, contribution);
    }
}
