package application;

import domain.model.BettingProgress;
import domain.model.GameConfig;
import domain.model.GamePhase;
import domain.model.GameState;
import domain.model.HandPositions;
import domain.model.Player;
import domain.model.PlayerState;
import domain.model.PlayerStatus;
import domain.model.PlayerType;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NextHandTest {
    @Test
    void rotatesDealerAndDealsOnlySurvivingFixedSeatsWithCarriedStacks() {
        GameState before = completed(1000, 1000, 1000, 1000, 1000, 1000);
        GameState next = new NextHand(new Random(1)).start(before);
        assertEquals(1, next.getDealerSeat());
        assertEquals(2, next.getSmallBlindSeat());
        assertEquals(3, next.getBigBlindSeat());
        assertEquals(4, next.getCurrentActorSeat().orElseThrow());
        assertEquals(Set.of("p0", "p1", "p2", "p3", "p4", "p5"),
                next.getBettingProgress().getPlayersAllowedToRaise());
        assertEquals(990, next.getPlayers().get(2).getChipStack());
        assertEquals(980, next.getPlayers().get(3).getChipStack());
        assertEquals(6000, next.getTotalChips());
        assertEquals(40, next.getRemainingDeck().size());
        assertNotEquals(before.getHandId(), next.getHandId());
        for (int i = 0; i < 6; i++) assertEquals("p" + i, next.getPlayers().get(i).getId());
    }

    @Test
    void fundedOpeningKeepsTheButtonAndContinuationRotatesIt() {
        GameState before = completed(1000, 1000, 1000, 1000, 1000, 1000);
        NextHand dealer = new NextHand(new Random(1));
        List<Player> roster = before.getPlayers();
        GameState opening = dealer.reseat(before, roster, false);
        assertEquals(0, opening.getDealerSeat());
        assertEquals(1, opening.getSmallBlindSeat());
        assertEquals(2, opening.getBigBlindSeat());
        GameState continuation = dealer.reseat(before, roster, true);
        assertEquals(1, continuation.getDealerSeat());
        assertEquals(2, continuation.getSmallBlindSeat());
        assertEquals(3, continuation.getBigBlindSeat());
    }

    @Test
    void reorderedRosterPostsBlindsAndSelectsActorByPhysicalSeat() {
        GameState before = completed(1000, 10, 19, 1000, 1000, 2971);
        List<Player> roster = new ArrayList<>(before.getPlayers());
        java.util.Collections.reverse(roster);

        GameState next = new NextHand(new Random(1)).reseat(before, roster, false);

        PlayerState small = next.getPlayerStates().get(1);
        PlayerState big = next.getPlayerStates().get(2);
        assertEquals("p1", small.getPlayer().getId());
        assertEquals("p2", big.getPlayer().getId());
        assertEquals(10, small.getRoundContribution());
        assertEquals(19, big.getHandContribution());
        assertEquals(PlayerStatus.ALL_IN, small.getStatus());
        assertEquals(PlayerStatus.ALL_IN, big.getStatus());
        assertEquals("p3", next.getCurrentActorId().orElseThrow());
        assertEquals(20, next.getCurrentBet());
        assertEquals(29, next.getPot());
        assertEquals(6000, next.getTotalChips());
    }

    @Test
    void headsUpShortSmallBlindRunsOutWithoutInventingAnAction() {
        GameState next = new NextHand(new Random(1)).start(completed(5995, 0, 0, 5, 0, 0));
        assertEquals(3, next.getDealerSeat());
        assertEquals(3, next.getSmallBlindSeat());
        assertEquals(0, next.getBigBlindSeat());
        assertTrue(next.getCurrentActorId().isEmpty());
        assertEquals(48, next.getRemainingDeck().size());
        assertEquals(PlayerStatus.ALL_IN, next.getPlayerStates().get(3).getStatus());
        for (int seat : new int[]{1, 2, 4, 5}) {
            assertEquals(PlayerStatus.ELIMINATED, next.getPlayerStates().get(seat).getStatus());
            assertTrue(next.getPlayerStates().get(seat).getHoleCards().isEmpty());
        }
    }

    @Test
    void loneActiveSmallBlindStillRespondsToShortAllInBigBlind() {
        GameState next = new NextHand(new Random(1)).start(completed(15, 0, 0, 5985, 0, 0));
        assertEquals(3, next.getCurrentActorSeat().orElseThrow());
        assertEquals(15, next.getCurrentBet());
        assertTrue(next.getBettingProgress().getPlayersAllowedToRaise().isEmpty());
        assertEquals(10, next.getPlayerStates().get(3).getRoundContribution());
    }

    @Test
    void refusesUnfinishedHandAndFinishedMatch() {
        NextHand service = new NextHand(new Random(1));
        assertThrows(IllegalStateException.class,
                () -> service.start(new domain.model.GameSetup().create(1)));
        assertThrows(IllegalStateException.class, () -> service.start(completed(6000, 0, 0, 0, 0, 0)));
    }

    private static GameState completed(long... stacks) {
        List<PlayerState> players = new ArrayList<>();
        for (int seat = 0; seat < 6; seat++) {
            players.add(new PlayerState(new Player("p" + seat, seat, PlayerType.HUMAN, stacks[seat]),
                    stacks[seat] == 0 ? PlayerStatus.ELIMINATED : PlayerStatus.ACTIVE,
                    List.of(), 0, 0));
        }
        return GameState.create(new GameConfig(), "old", GamePhase.COMPLETION, players,
                new HandPositions(0, 1, 2), java.util.Optional.empty(), List.of(), List.of(),
                new BettingProgress(0, 20, Set.of(), Set.of()));
    }
}
