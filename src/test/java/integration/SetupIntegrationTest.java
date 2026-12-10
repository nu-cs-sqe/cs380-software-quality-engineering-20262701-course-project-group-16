package integration;

import domain.model.BettingHistory;
import domain.model.BoardState;
import domain.model.HandContext;
import static application.FundedTableFixture.dealPreparedTable;

import org.junit.jupiter.api.Tag;
import domain.model.GameConfig;
import domain.model.GamePhase;
import domain.model.GameSetup;
import domain.model.GameState;
import domain.model.GameView;
import domain.model.PlayerState;
import domain.model.Card;
import domain.model.Deck;
import domain.model.RoundState;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

@Tag("integration")
class SetupIntegrationTest {
    @Test
    void IG_01() {
        GameState setup = setup();
        GameState state = dealPreparedTable(setup, new Random(7));
        assertEquals(40, state.getRemainingDeck().size());
        Deck reference = new Deck(new Random(7));
        reference.shuffle();
        List<Card> order = reference.deal(52);
        assertEquals(List.of(order.get(0), order.get(6)),
                state.getPlayerStates().get(1).getHoleCards());
        assertEquals(List.of(order.get(5), order.get(11)),
                state.getPlayerStates().get(0).getHoleCards());
        assertEquals(GamePhase.PREFLOP, state.getPhase());
        assertEquals(3, state.getCurrentActorSeat().orElseThrow());
        assertEquals(990, state.getPlayers().get(1).getChipStack());
        assertEquals(980, state.getPlayers().get(2).getChipStack());
        assertEquals(30, state.getPot());
        assertEquals(6000, state.getTotalChips());
        Set<Card> seen = new HashSet<>();
        for (PlayerState player : state.getPlayerStates()) {
            assertEquals(2, player.getHoleCards().size());
            for (Card card : player.getHoleCards()) {
                assertTrue(seen.add(card));
            }
        }
        assertEquals(12, seen.size());
        for (Card card : state.getRemainingDeck()) {
            assertTrue(seen.add(card));
        }
        assertEquals(52, seen.size());
        for (int viewerSeat : new int[]{0, 5}) {
            GameView view = state.viewFor(state.getPlayers().get(viewerSeat).getId());
            for (int seat = 0; seat < 6; seat++) {
                assertEquals(seat == viewerSeat ? 2 : 0,
                    view.getPlayers().get(seat).getHoleCards().size());
            }
        }
        assertEquals(GamePhase.SETUP, setup.getPhase());
        assertTrue(setup.getPlayerStates().get(0).getHoleCards().isEmpty());
    }

    @Test
    void IG_02() {
        GameState setup = setup();
        GameState valid = dealPreparedTable(setup, new Random(7));
        List<PlayerState> players = new ArrayList<>(valid.getPlayerStates());
        List<Card> remaining = valid.getRemainingDeck();
        Card first = players.get(0).getHoleCards().get(0);
        Card sameValue = new Card(first.getRank(), first.getSuit());
        assertNotSame(first, sameValue);
        PlayerState other = players.get(1);
        players.set(1, new PlayerState(other.getPlayer(), other.getStatus(),
                List.of(sameValue, other.getHoleCards().get(1)),
                other.getRoundContribution(), other.getHandContribution()));
        assertThrows(IllegalArgumentException.class, () -> preflop(setup, players, remaining));
        assertEquals(40, valid.getRemainingDeck().size());
        assertEquals(6000, valid.getTotalChips());
    }

    private static GameState setup() {
        Random dealer = new Random() {
            @Override public int nextInt(int bound) {
                return 0;
            }
        };
        return new GameSetup(new GameConfig(), dealer).create(Set.of(0, 1));
    }

    private static GameState preflop(GameState setup, List<PlayerState> players,
            List<Card> remaining) {
        return new GameState(
                new HandContext(setup.getConfig(), setup.getHandId(), setup.getPositions()),
                players,
                new BoardState(List.of(), remaining),
                new RoundState(GamePhase.PREFLOP, setup.getCurrentActorId(),
                        setup.getBettingProgress()),
                new BettingHistory());
    }
}
