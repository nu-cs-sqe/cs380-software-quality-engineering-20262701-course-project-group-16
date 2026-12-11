package integration;

import org.junit.jupiter.api.Tag;
import static application.FundedTableFixture.dealtHand;

import application.FundedTableFixture;
import application.GameInitializer;
import application.SetupSession;
import application.SetupView;

import domain.model.GameConfig;
import domain.model.GameState;
import domain.model.PlayerType;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

class SetupSessionIntegrationTest {
    @Tag("integration")
    @Test
    void noMatchHasNoDisplayAndHidingIsSafe() {
        SetupSession session = new SetupSession();
        assertTrue(session.getView().isEmpty());
        assertDoesNotThrow(session::hideCards);
        assertTrue(session.getView().isEmpty());
    }

    @Tag("unit")
    @Test
    void cannotRevealBeforeStarting() {
        assertThrows(IllegalStateException.class, new SetupSession()::revealCards);
    }

    @Tag("unit")
    @Test
    void cannotSelectBeforeStarting() {
        assertThrows(IllegalStateException.class, () -> new SetupSession().selectViewer("any"));
    }

    @Tag("integration")
    @ParameterizedTest
    @CsvSource({"1, 0", "6, 3"})
    void startsAtHumanCountBoundariesWithHiddenCards(int humans, int firstViewer) {
        SetupSession session = session();
        FundedTableFixture.open(session, humans);
        SetupView view = view(session);
        assertEquals(6, view.getPlayers().size());
        assertEquals(humans, view.getPlayers().stream()
                .filter(player -> player.getType() == PlayerType.HUMAN).count());
        assertEquals(firstViewer, view.getViewerSeat());
        assertTrue(view.getHoleCards().isEmpty());
        assertEquals(40, view.getRemainingCardCount());
        assertEquals(30, view.getPot());
        assertEquals(6000, view.getPlayers().stream()
                .mapToLong(player -> player.getChipStack()).sum() + view.getPot());
    }

    @Tag("integration")
    @ParameterizedTest
    @ValueSource(ints = {0, 7})
    void invalidInitialStartDoesNotCreateAMatch(int humans) {
        SetupSession session = new SetupSession();
        assertThrows(IllegalArgumentException.class,
                () -> FundedTableFixture.open(session, humans));
        assertTrue(session.getView().isEmpty());
    }

    @Tag("integration")
    @ParameterizedTest
    @ValueSource(ints = {Integer.MIN_VALUE, -1, 6, Integer.MAX_VALUE})
    void failedRestartKeepsMatchButHidesCards(int invalidSeat) {
        SetupSession session = session();
        FundedTableFixture.open(session, 2);
        session.revealCards();
        SetupView before = view(session);
        assertEquals(2, before.getHoleCards().size());
        Set<Integer> selectedSeats = Set.of(invalidSeat);
        assertThrows(IllegalArgumentException.class,
                () -> FundedTableFixture.open(session, selectedSeats));
        SetupView after = view(session);
        assertEquals(before.getPlayers(), after.getPlayers());
        assertEquals(before.getPot(), after.getPot());
        assertEquals(40, after.getRemainingCardCount());
        assertTrue(after.getHoleCards().isEmpty());
    }

    @Tag("integration")
    @Test
    void revealShowsOnlySelectedHumanCardsAndHideClearsThem() {
        SetupSession session = session();
        FundedTableFixture.open(session, 2);
        SetupView hidden = view(session);
        session.selectViewer(hidden.getPlayers().get(1).getId());
        session.revealCards();
        SetupView revealed = view(session);
        GameState reference = dealtHand(initializer(), Set.of(0, 1));
        assertEquals(reference.getPlayerStates().get(1).getHoleCards(), revealed.getHoleCards());
        assertEquals(1, revealed.getViewerSeat());
        assertTrue(hidden.getHoleCards().isEmpty());
        assertEquals(0, revealed.getPositions().getDealerSeat());
        assertEquals(1, revealed.getPositions().getSmallBlindSeat());
        assertEquals(2, revealed.getPositions().getBigBlindSeat());
        assertEquals(3, revealed.getCurrentActorSeat());
        assertThrows(UnsupportedOperationException.class, () -> revealed.getHoleCards().clear());
        assertThrows(UnsupportedOperationException.class, () -> revealed.getPlayers().clear());
        session.hideCards();
        assertTrue(view(session).getHoleCards().isEmpty());
        assertEquals(2, revealed.getHoleCards().size());
    }

    @Tag("integration")
    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void everyViewerSelectionRequiresANewReveal(int seat) {
        SetupSession session = session();
        FundedTableFixture.open(session, 2);
        session.revealCards();
        session.selectViewer(view(session).getPlayers().get(seat).getId());
        assertEquals(seat, view(session).getViewerSeat());
        assertTrue(view(session).getHoleCards().isEmpty());
    }

    @Tag("integration")
    @ParameterizedTest
    @ValueSource(strings = {"blank", "missing", "bot"})
    void rejectsInvalidViewerAndHidesPreviousCards(String value) {
        SetupSession session = session();
        FundedTableFixture.open(session, 2);
        session.revealCards();
        SetupView before = view(session);
        String id = value.equals("blank") ? " "
                : value.equals("bot") ? before.getPlayers().get(2).getId() : "missing";
        assertThrows(IllegalArgumentException.class, () -> session.selectViewer(id));
        assertEquals(0, view(session).getViewerSeat());
        assertEquals(before.getPlayers(), view(session).getPlayers());
        assertTrue(view(session).getHoleCards().isEmpty());
    }

    @Tag("integration")
    @Test
    void newMatchResetsViewerAndHidesOldCards() {
        SetupSession session = session();
        FundedTableFixture.open(session, 2);
        session.selectViewer(view(session).getPlayers().get(1).getId());
        session.revealCards();
        SetupView first = view(session);
        FundedTableFixture.open(session, 1);
        SetupView second = view(session);
        assertNotEquals(first.getPlayers().get(0).getId(), second.getPlayers().get(0).getId());
        assertEquals(0, second.getViewerSeat());
        assertTrue(second.getHoleCards().isEmpty());
        assertEquals(1, second.getPlayers().stream()
                .filter(player -> player.getType() == PlayerType.HUMAN).count());
        assertEquals(2, first.getHoleCards().size());
    }

    private static SetupView view(SetupSession session) {
        assertTrue(session.getView().isPresent(), "A started match must have display data");
        return session.getView().orElseThrow();
    }

    private static SetupSession session() {
        return FundedTableFixture.session(new GameConfig(), firstSeat(), new Random(7));
    }

    private static GameInitializer initializer() {
        return new GameInitializer(new GameConfig(), firstSeat(), new Random(7));
    }

    private static Random firstSeat() {
        return new Random() {
            @Override public int nextInt(int bound) {
                return 0;
            }
        };
    }
}
