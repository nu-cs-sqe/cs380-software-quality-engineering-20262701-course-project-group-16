package domain.model;

import org.junit.jupiter.api.Tag;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class GameViewTest {

    @Tag("integration")
    @Test
    void GV_01() {
        FoundationFixtures.Fixture tableFixture = FoundationFixtures.fixture();
        tableFixture.board(GamePhase.FLOP, 3);
        GameState state = tableFixture.build();
        GameView view = state.viewFor("p0");

        assertEquals("p0", view.getViewerId());
        assertSame(state.getConfig(), view.getConfig());
        assertEquals("h1", view.getHandId());
        assertEquals(GamePhase.FLOP, view.getPhase());
        assertSame(state.getPositions(), view.getPositions());
        assertEquals(state.getCurrentActorId(), view.getCurrentActorId());
        assertEquals(state.getCommunityCards(), view.getCommunityCards());
        assertEquals(0, view.getPot());
        assertEquals(0, view.getCurrentBet());
        assertEquals(20, view.getLastFullRaiseSize());
        assertEquals(FoundationFixtures.allIds(), view.getPlayersToAct());
        assertEquals(FoundationFixtures.allIds(), view.getPlayersAllowedToRaise());
        assertEquals(2, view.getPlayers().get(0).getHoleCards().size());
        for (int seat = 1; seat < 6; seat++) assertTrue(view.getPlayers().get(seat)
                .getHoleCards().isEmpty());
        assertEquals(37, state.getRemainingDeck().size());
    }

    @Tag("integration")
    @Test
    void GV_02() {
        FoundationFixtures.Fixture tableFixture = FoundationFixtures.fixture();
        tableFixture.deal();
        GameState state = tableFixture.build();
        GameView view = state.viewFor("p4");

        assertEquals(state.getPlayerStates().get(4).getHoleCards(),
                view.getPlayers().get(4).getHoleCards());
        assertTrue(view.getPlayers().get(0).getHoleCards().isEmpty());
    }

    @Tag("integration")
    @Test
    void GV_03() {
        assertTrue(FoundationFixtures.fixture().build().viewFor("p0").getPlayers().get(0)
                .getHoleCards().isEmpty());
    }

    @Tag("integration")
    @Test
    void GV_04_concealedViewStaysHiddenWhenOwnerReveals() {
        FoundationFixtures.Fixture tableFixture = FoundationFixtures.fixture();
        tableFixture.deal();
        GameState state = tableFixture.build();

        GameView hidden = state.viewFor("p4", false);
        GameView revealed = state.viewFor("p4", true);

        assertEquals("p4", hidden.getViewerId());
        assertTrue(hidden.getViewer().getHoleCards().isEmpty());
        assertEquals(state.getPlayerStates().get(4).getHoleCards(),
                revealed.getViewer().getHoleCards());
        assertEquals(2, revealed.getPlayers().get(4).getHoleCards().size());
        assertTrue(hidden.getPlayers().stream().allMatch(seat -> seat.getHoleCards().isEmpty()));
    }

    @Tag("unit")
    @Test
    void GV_05() {
        assertThrows(IllegalArgumentException.class,
                () -> FoundationFixtures.fixture().build().viewFor(""));
    }

    @Tag("unit")
    @Test
    void GV_06() {
        assertThrows(IllegalArgumentException.class,
                () -> FoundationFixtures.fixture().build().viewFor(" "));
    }

    @Tag("unit")
    @Test
    void GV_07() {
        assertThrows(IllegalArgumentException.class,
                () -> FoundationFixtures.fixture().build().viewFor("unknown"));
    }

    @Tag("integration")
    @Test
    void GV_08() {
        FoundationFixtures.Fixture tableFixture = FoundationFixtures.fixture();
        tableFixture.board(GamePhase.FLOP, 3);
        GameView view = tableFixture.build().viewFor("p0");

        assertThrows(UnsupportedOperationException.class, () -> view.getPlayers().clear());
        assertThrows(UnsupportedOperationException.class, () -> view.getCommunityCards().clear());
        assertThrows(UnsupportedOperationException.class, () -> view.getPlayersToAct().clear());
        assertThrows(UnsupportedOperationException.class,
                () -> view.getPlayersAllowedToRaise().clear());
    }

}
