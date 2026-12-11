package domain.model;


import org.junit.jupiter.api.Tag;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class GameStateTest {
    private static FoundationFixtures.Fixture fixture() {
        return FoundationFixtures.fixture();
    }

    private static Set<String> ids() {
        return FoundationFixtures.allIds();
    }

    @Tag("unit")
    @Test
    void GS_01() {
        FoundationFixtures.Fixture tableFixture = fixture();
        GameState state = tableFixture.build();

        assertSame(tableFixture.config, state.getConfig());
        assertEquals("h1", state.getHandId());
        assertEquals(GamePhase.SETUP, state.getPhase());
        assertEquals(6, state.getPlayers().size());
        assertEquals(6, state.getPlayerStates().size());
        assertEquals(0, state.getDealerSeat());
        assertEquals(1, state.getSmallBlindSeat());
        assertEquals(2, state.getBigBlindSeat());
        assertEquals("p3", state.getCurrentActorId().orElseThrow());
        assertEquals(3, state.getCurrentActorSeat().orElseThrow());
        assertSame(tableFixture.positions, state.getPositions());
        assertSame(tableFixture.betting, state.getBettingProgress());
        assertEquals(0, state.getCurrentBet());
        assertEquals(20, state.getLastFullRaiseSize());
        assertEquals(0, state.getPot());
        assertEquals(6000, state.getTotalChips());
        assertTrue(state.getCommunityCards().isEmpty());
        assertTrue(state.getRemainingDeck().isEmpty());
    }

    @Tag("unit")
    @Test
    void GS_02() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.player(1, 990, PlayerStatus.ACTIVE, 10, 10);
        tableFixture.player(2, 980, PlayerStatus.ACTIVE, 20, 20);
        tableFixture.betting = new BettingProgress(20, 20, ids(), ids());
        GameState state = tableFixture.build();

        assertEquals(30, state.getPot());
        assertEquals(6000, state.getTotalChips());
        assertEquals(10, state.getCommittedChips(1));
        assertEquals(20, state.getCommittedChips(2));
    }

    @Tag("unit")
    @Test
    void GS_03() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.player(0, 970, PlayerStatus.ACTIVE, 10, 30);
        tableFixture.betting = new BettingProgress(10, 20, ids(), ids());
        GameState state = tableFixture.build();

        assertEquals(30, state.getPot());
        assertEquals(6000, state.getTotalChips());
    }

    @Tag("unit")
    @Test
    void GS_06() {
        GameConfig config = new GameConfig();
        HandPositions positions = new HandPositions(0, 1, 2);
        assertThrows(IllegalArgumentException.class,
                () -> new HandContext(config, "", positions));
    }

    @Tag("unit")
    @Test
    void GS_07() {
        GameConfig config = new GameConfig();
        HandPositions positions = new HandPositions(0, 1, 2);
        assertThrows(IllegalArgumentException.class,
                () -> new HandContext(config, " ", positions));
    }

    @Tag("integration")
    @Test
    void GS_14() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.players.remove(5);

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("integration")
    @Test
    void GS_15() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.players.add(tableFixture.players.get(0));

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("integration")
    @Test
    void GS_17() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.players.set(1, tableFixture.players.get(0));

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("integration")
    @Test
    void GS_18() {
        FoundationFixtures.Fixture tableFixture = fixture();
        Player duplicateId = new Player("p0", 1, PlayerType.HUMAN, 1000);
        PlayerState secondSeat = new PlayerState(duplicateId, PlayerStatus.ACTIVE, List.of(), 0, 0);
        tableFixture.players.set(1, secondSeat);

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("integration")
    @Test
    void GS_19() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.positions = new HandPositions(0, 2, 1);

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("unit")
    @Test
    void GS_20() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.player(0, 999, PlayerStatus.ACTIVE, 0, 0);

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("unit")
    @Test
    void GS_21() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.player(0, 1001, PlayerStatus.ACTIVE, 0, 0);

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("unit")
    @Test
    void GS_22() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.player(0, 980, PlayerStatus.ACTIVE, 20, 20);
        tableFixture.betting = new BettingProgress(19, 20, ids(), ids());

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("unit")
    @Test
    void GS_23() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.betting = new BettingProgress(1, 20, ids(), ids());

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("unit")
    @Test
    void GS_24() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.betting = new BettingProgress(0, 19, ids(), ids());

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("integration")
    @Test
    void GS_25() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.actor = Optional.of("unknown");
        tableFixture.betting = new BettingProgress(0, 20, Set.of("unknown"), Set.of());

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("integration")
    @Test
    void GS_26() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.betting = new BettingProgress(0, 20, Set.of("p3"), Set.of("unknown"));

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("integration")
    @Test
    void GS_27() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.player(0, 1000, PlayerStatus.FOLDED, 0, 0);

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("integration")
    @Test
    void GS_28() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.player(0, 0, PlayerStatus.ALL_IN, 1000, 1000);
        tableFixture.betting = new BettingProgress(1000, 20, ids(), Set.of("p3"));

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("integration")
    @Test
    void GS_29() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.player(0, 1000, PlayerStatus.FOLDED, 0, 0);
        tableFixture.betting = new BettingProgress(0, 20, Set.of("p3"), Set.of("p0"));

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("integration")
    @Test
    void GS_30() {
        FoundationFixtures.Fixture table = fixture();
        table.actor = Optional.of("unknown");
        table.betting = new BettingProgress(0, 20, Set.of("p3", "unknown"), Set.of());
        assertThrows(IllegalArgumentException.class, table::build);
    }

    @Tag("unit")
    @Test
    void GS_31() {
        BettingProgress bets = new BettingProgress(0, 20, Set.of("p3"), Set.of());
        assertThrows(IllegalArgumentException.class,
                () -> new RoundState(GamePhase.SETUP, Optional.of(" "), bets));
    }

    @Tag("unit")
    @Test
    void GS_32() {
        BettingProgress bets = new BettingProgress(0, 20, Set.of("p3"), Set.of());
        assertThrows(IllegalArgumentException.class,
                () -> new RoundState(GamePhase.SETUP, Optional.empty(), bets));
    }

    @Tag("unit")
    @Test
    void GS_33() {
        BettingProgress bets = new BettingProgress(0, 20, Set.of("p0"), Set.of());
        assertThrows(IllegalArgumentException.class,
                () -> new RoundState(GamePhase.SETUP, Optional.of("p3"), bets));
    }

    @Tag("unit")
    @Test
    void GS_34() {
        BettingProgress bets = new BettingProgress(0, 20, Set.of(), Set.of());
        assertThrows(IllegalArgumentException.class,
                () -> new RoundState(GamePhase.SETUP, Optional.of("p3"), bets));
    }

    @Tag("integration")
    @Test
    void GS_35() {
        FoundationFixtures.Fixture tableFixture = fixture();
        Collections.reverse(tableFixture.players);
        GameState state = tableFixture.build();
        tableFixture.players.clear();
        assertEquals(0, state.getPlayerStates().get(0).getPlayer().getSeat());
        assertEquals(5, state.getPlayers().get(5).getSeat());
        assertEquals(6, state.getPlayerStates().size());
    }

    @Tag("unit")
    @Test
    void GS_36() {
        GameState state = fixture().build();

        assertThrows(UnsupportedOperationException.class, () -> state.getPlayers().clear());
        assertThrows(UnsupportedOperationException.class, () -> state.getPlayerStates().clear());
    }

    @Tag("unit")
    @Test
    void GS_37() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.actor = java.util.Optional.empty();
        tableFixture.betting = new BettingProgress(0, 20, Set.of(), Set.of());
        GameState state = tableFixture.build();

        assertTrue(state.getCurrentActorId().isEmpty());
        assertTrue(state.getCurrentActorSeat().isEmpty());
    }

    @Tag("integration")
    @Test
    void GS_38() {
        FoundationFixtures.Fixture tableFixture = fixture();
        for (int seat :  new int[]{1, 2, 3, 5}) tableFixture.player(seat, 0,
                PlayerStatus.ELIMINATED, 0, 0);
        tableFixture.player(0, 3000, PlayerStatus.ACTIVE, 0, 0);
        tableFixture.player(4, 3000, PlayerStatus.ACTIVE, 0, 0);
        tableFixture.positions = new HandPositions(0, 0, 4);
        tableFixture.actor = java.util.Optional.of("p0");
        tableFixture.betting = new BettingProgress(0, 20, Set.of("p0", "p4"), Set.of("p0", "p4"));
        GameState state = tableFixture.build();

        assertEquals(6, state.getPlayers().size());
        assertEquals(0, state.getSmallBlindSeat());
        assertEquals(4, state.getBigBlindSeat());
        assertEquals(4, state.getPlayers().get(4).getSeat());
    }

    @Tag("unit")
    @Test
    void GS_39() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.config = new GameConfig(Long.MAX_VALUE/6, 10, 20);
        tableFixture.player(0, Long.MAX_VALUE, PlayerStatus.ACTIVE, 0, 0);

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("unit")
    @Test
    void GS_40() {
        FoundationFixtures.Fixture tableFixture = fixture();
        long stack = Long.MAX_VALUE/6;
        tableFixture.config = new GameConfig(stack, 10, 20);
        for (int seat = 0; seat < 6; seat++) tableFixture.player(seat, stack, PlayerStatus.ACTIVE,
                0, 0);
        assertEquals(stack*6, tableFixture.build().getTotalChips());
    }

    @Tag("unit")
    @Test
    void GS_41() {
        assertThrows(IllegalArgumentException.class, () -> fixture().build().getCommittedChips(-1));
    }

    @Tag("unit")
    @Test
    void GS_42() {
        assertThrows(IllegalArgumentException.class, () -> fixture().build().getCommittedChips(6));
    }

    @Tag("unit")
    @Test
    void GS_43() {
        GameState state = fixture().build();

        assertEquals(0, state.getCommittedChips(0));
        assertEquals(0, state.getCommittedChips(5));
    }

    @Tag("integration")
    @Test
    void GS_44() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.board(GamePhase.PREFLOP, 0);
        GameState state = tableFixture.build();

        assertEquals(GamePhase.PREFLOP, state.getPhase());
        assertEquals(0, state.getCommunityCards().size());
        assertEquals(40, state.getRemainingDeck().size());
    }

    @Tag("integration")
    @Test
    void GS_45() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.board(GamePhase.FLOP, 3);
        GameState state = tableFixture.build();

        assertEquals(GamePhase.FLOP, state.getPhase());
        assertEquals(3, state.getCommunityCards().size());
        assertEquals(37, state.getRemainingDeck().size());
    }

    @Tag("integration")
    @Test
    void GS_46() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.board(GamePhase.TURN, 4);
        GameState state = tableFixture.build();

        assertEquals(GamePhase.TURN, state.getPhase());
        assertEquals(4, state.getCommunityCards().size());
        assertEquals(36, state.getRemainingDeck().size());
    }

    @Tag("integration")
    @Test
    void GS_47() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.board(GamePhase.RIVER, 5);
        GameState state = tableFixture.build();

        assertEquals(GamePhase.RIVER, state.getPhase());
        assertEquals(5, state.getCommunityCards().size());
        assertEquals(35, state.getRemainingDeck().size());
    }

    @Tag("integration")
    @Test
    void GS_48() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.board(GamePhase.SHOWDOWN, 5);
        GameState state = tableFixture.build();

        assertEquals(GamePhase.SHOWDOWN, state.getPhase());
        assertEquals(5, state.getCommunityCards().size());
        assertEquals(35, state.getRemainingDeck().size());
    }

    @Tag("integration")
    @Test
    void GS_49() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.board(GamePhase.SETUP, 3);

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("integration")
    @Test
    void GS_50() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.board(GamePhase.PREFLOP, 3);

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("integration")
    @Test
    void GS_51() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.board(GamePhase.FLOP, 2);

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("integration")
    @Test
    void GS_52() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.board(GamePhase.FLOP, 4);

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("integration")
    @Test
    void GS_53() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.board(GamePhase.TURN, 3);

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("integration")
    @Test
    void GS_54() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.board(GamePhase.TURN, 5);

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("integration")
    @Test
    void GS_55() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.board(GamePhase.RIVER, 4);

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("integration")
    @Test
    void GS_56() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.board(GamePhase.RIVER, 6);

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("integration")
    @Test
    void GS_57() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.board(GamePhase.SHOWDOWN, 4);

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("integration")
    @Test
    void GS_58() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.board(GamePhase.COMPLETION, 2);

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("unit")
    @ParameterizedTest
    @ValueSource(ints = {0, 3, 4, 5})
    void aPaidHandPreservesTheBoardSizeAtWhichPlayEnded(int size) {
        FoundationFixtures.Fixture paid = fixture();
        paid.board(GamePhase.COMPLETION, size);
        GameState state = paid.build();

        assertEquals(GamePhase.COMPLETION, state.getPhase());
        assertEquals(size, state.getCommunityCards().size());
        assertEquals(0, state.getPot());
    }

    @Tag("unit")
    @Test
    void GS_59_rejectsHoleCardsSharedByTwoSeats() {
        FoundationFixtures.Fixture hand = fixture();
        hand.deal();
        PlayerState secondSeat = hand.players.get(1);
        Player player = secondSeat.getPlayer();
        PlayerStatus status = secondSeat.getStatus();
        List<Card> firstSeatCards = hand.players.get(0).getHoleCards();
        PlayerState duplicateHolding = new PlayerState(player, status, firstSeatCards, 0, 0);

        hand.players.set(1, duplicateHolding);

        assertThrows(IllegalArgumentException.class, hand::build);
    }

    @Tag("integration")
    @Test
    void GS_60() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.deal();
        tableFixture.deck.add(new Card(Rank.TWO, Suit.CLUBS));

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("unit")
    @Test
    void GS_61() {
        Card card = new Card(Rank.ACE, Suit.SPADES);
        assertThrows(IllegalArgumentException.class,
                () -> new BoardState(List.of(card), List.of(card)));
    }

    @Tag("integration")
    @Test
    void GS_62() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.board(GamePhase.FLOP, 3);
        tableFixture.community.set(0, new Card(Rank.TWO, Suit.CLUBS));

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("unit")
    @Test
    void GS_63() {
        Card card = new Card(Rank.ACE, Suit.SPADES);
        assertThrows(IllegalArgumentException.class,
                () -> new BoardState(List.of(card, card), List.of()));
    }

    @Tag("unit")
    @Test
    void GS_64() {
        Card card = new Card(Rank.ACE, Suit.SPADES);
        assertThrows(IllegalArgumentException.class,
                () -> new BoardState(List.of(), List.of(card, card)));
    }

    @Tag("unit")
    @Test
    void GS_67() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.deal();
        tableFixture.players.set(0,
                new PlayerState(tableFixture.players.get(0).getPlayer(), PlayerStatus.ACTIVE,
                List.of(), 0, 0));

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("unit")
    @Test
    void GS_68() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.deal();
        tableFixture.phase = GamePhase.SETUP;

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("unit")
    @Test
    void GS_69() {
        BettingProgress bets = new BettingProgress(0, 20, Set.of("p3"), Set.of());
        assertThrows(IllegalArgumentException.class,
                () -> new RoundState(GamePhase.SHOWDOWN, Optional.of("p3"), bets));
    }

    @Tag("unit")
    @Test
    void GS_70() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.board(GamePhase.COMPLETION, 5);
        tableFixture.player(0, 990, PlayerStatus.ACTIVE, 0, 10);

        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }

    @Tag("unit")
    @Test
    void GS_71() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.phase = GamePhase.COMPLETION;
        tableFixture.actor = java.util.Optional.empty();
        for (int seat = 0; seat < 6; seat++) {
            if (seat == 4) {
                tableFixture.player(seat, 6000, PlayerStatus.ACTIVE, 0, 0);
            } else {
                tableFixture.player(seat, 0, PlayerStatus.ELIMINATED, 0, 0);
            }
        }
        tableFixture.betting = new BettingProgress(0, 20, Set.of(), Set.of());
        GameState state = tableFixture.build();

        assertEquals(0, state.getPot());
        assertEquals(6000, state.getPlayers().get(4).getChipStack());
    }

    @Tag("unit")
    @Test
    void GS_72() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.board(GamePhase.FLOP, 3);
        GameState state = tableFixture.build();
        tableFixture.community.clear();
        tableFixture.deck.clear();
        assertEquals(3, state.getCommunityCards().size());
        assertEquals(37, state.getRemainingDeck().size());
        assertThrows(UnsupportedOperationException.class, () -> state.getCommunityCards().clear());
        assertThrows(UnsupportedOperationException.class, () -> state.getRemainingDeck().clear());
    }

    @Tag("unit")
    @Test
    void GS_73() {
        FoundationFixtures.Fixture tableFixture = fixture();
        tableFixture.phase = GamePhase.COMPLETION;
        tableFixture.actor = java.util.Optional.empty();
        tableFixture.player(0, 0, PlayerStatus.ALL_IN, 0, Long.MAX_VALUE);
        tableFixture.player(1, 0, PlayerStatus.ALL_IN, 0, Long.MAX_VALUE);
        tableFixture.betting = new BettingProgress(0, 20, Set.of(), Set.of());
        assertThrows(IllegalArgumentException.class, tableFixture::build);
    }
}
