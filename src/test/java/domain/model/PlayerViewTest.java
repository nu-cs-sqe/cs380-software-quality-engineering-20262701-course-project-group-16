package domain.model;

import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class PlayerViewTest {

    @Test
    void PV_01() {
        FoundationFixtures.Fixture tableFixture = FoundationFixtures.fixture();
        tableFixture.player(1, 990, PlayerStatus.ACTIVE, 10, 10);
        tableFixture.betting = new BettingProgress(10, 20, FoundationFixtures.allIds(),
                FoundationFixtures.allIds());
        tableFixture.deal();
        PlayerView playerView = tableFixture.build().viewFor("p1").getPlayers().get(1);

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
        FoundationFixtures.Fixture tableFixture = FoundationFixtures.fixture();
        tableFixture.deal();
        PlayerView playerView = tableFixture.build().viewFor("p0").getPlayers().get(0);

        assertThrows(UnsupportedOperationException.class, () -> playerView.getHoleCards().clear());
    }

    @Test
    void PV_03() {
        FoundationFixtures.Fixture tableFixture = FoundationFixtures.fixture();
        tableFixture.deal();
        PlayerView playerView = tableFixture.build().viewFor("p0").getPlayers().get(5);

        assertEquals(5, playerView.getSeat());
        assertEquals(1000, playerView.getChipStack());
        assertTrue(playerView.getHoleCards().isEmpty());
    }

}
