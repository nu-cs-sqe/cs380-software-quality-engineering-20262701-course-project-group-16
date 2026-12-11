package domain.model;

import org.junit.jupiter.api.Tag;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.junit.jupiter.api.Assertions.*;

@Tag("integration")
class PotSettlementTest {
    private static final int FIXTURE_BOARD_SIZE = 5;
    private static final int RANKS_PER_SUIT = 13;
    private static final int CARDS_PER_SEAT = 2;

    @Test
    void foldedContributionLevelsCannotCreateExtraOddChipsInTheSameTiedPot() {
        GameState hand = table(new long[]{140, 140, 21, 42, 63, 0}, Set.of(0, 1));
        Settlement paid = new PotSettlement((first, second) -> 0).settle(hand);
        assertEquals(203L, paid.getPayouts().get("p0"));
        assertEquals(203L, paid.getPayouts().get("p1"));
    }

    @Test
    void paysEachSidePotOnlyToEligiblePlayersAndReturnsUncalledChips() {
        GameState before = table(new long[]{10, 20, 30, 20, 0, 0}, Set.of(0, 1, 2));
        // Lower seat is stronger: seat0 wins main40, seat1 wins side30, seat2 refunded10.
        Settlement paid = new PotSettlement((a, b) -> Integer.compare(seat(b), seat(a)))
                .settle(before);
        assertEquals(List.of(Map.of("p0", 40L), Map.of("p1", 30L)), paid.getPots());
        assertEquals(40L, paid.getPayouts().get("p0"));
        assertEquals(30L, paid.getPayouts().get("p1"));
        assertEquals(10L, paid.getRefunds().get("p2"));
        assertEquals(0L, paid.getPayouts().get("p2"));
        assertEquals(40L, paid.getContestedPayouts().get("p0"));
        assertEquals(30L, paid.getContestedPayouts().get("p1"));
        assertEquals(GamePhase.COMPLETION, paid.getState().getPhase());
        assertEquals(0, paid.getState().getPot());
        assertEquals(6000, paid.getState().getTotalChips());
        assertEquals(80, before.getPot());
        assertEquals(970, before.getPlayers().get(2).getChipStack());
        assertEquals(980, paid.getState().getPlayers().get(2).getChipStack());
        assertThrows(UnsupportedOperationException.class, () -> paid.getPayouts().put("p0", 0L));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 5})
    void splitsTiedPotAndAwardsOddChipClockwiseAfterDealer(int dealer) {
        GameState base = table(new long[]{5, 5, 5, 0, 0, 0}, Set.of(0, 1));
        GameState before = withDealer(base, dealer);
        Settlement paid = new PotSettlement((a, b) -> 0).settle(before);
        assertEquals(dealer == 0 ? 7L : 8L, paid.getPayouts().get("p0"));
        assertEquals(dealer == 0 ? 8L : 7L, paid.getPayouts().get("p1"));
        assertEquals(0L, paid.getPayouts().get("p2"));
        assertEquals(6000, paid.getState().getTotalChips());
    }

    @Test
    void uncontestedAwardAndRefundNeverCountAsContestedShowdownPayouts() {
        GameState before = table(new long[]{10, 20, 0, 0, 0, 0}, Set.of(1));
        Settlement paid = new PotSettlement((a, b) -> {
            throw new AssertionError("No comparison");
        })
                .settle(before);
        assertEquals(20L, paid.getPayouts().get("p1"));
        assertEquals(10L, paid.getRefunds().get("p1"));
        assertTrue(paid.getContestedPayouts().values().stream().allMatch(n -> n == 0));
    }

    @Test
    void soleEligibleSidePotIsPaidWithoutCreditingAContestedWin() {
        GameState before = table(new long[]{10, 20, 20, 0, 0, 0}, Set.of(0, 1));
        Settlement paid = new PotSettlement((a, b) -> Integer.compare(seat(b), seat(a)))
                .settle(before);
        assertEquals(30L, paid.getPayouts().get("p0"));
        assertEquals(20L, paid.getPayouts().get("p1"));
        assertEquals(0L, paid.getContestedPayouts().get("p1"));
    }

    @Test
    void zeroPotFinishesWithoutInventingAPayout() {
        Settlement paid = new PotSettlement((a, b) -> {
            throw new AssertionError("A zero pot needs no comparison");
        }).settle(table(new long[6], Set.of(0, 1)));
        assertEquals(0, paid.getState().getPot());
        assertTrue(paid.getPayouts().values().stream().allMatch(n -> n == 0));
    }

    @Test
    void rejectsUnfinishedAndAlreadyCompletedHands() {
        PotSettlement service = new PotSettlement();
        GameState opening = FoundationFixtures.fixture().build();
        assertThrows(IllegalStateException.class, () -> service.settle(opening));
        GameState completed = service.settle(table(new long[6], Set.of(0, 1))).getState();
        assertThrows(IllegalStateException.class, () -> service.settle(completed));
    }

    @Test
    void failedComparisonDoesNotModifyTheUnpaidState() {
        GameState before = table(new long[]{10, 10, 0, 0, 0, 0}, Set.of(0, 1));
        assertThrows(IllegalStateException.class, () -> new PotSettlement((a, b) -> {
            throw new IllegalStateException("Comparison failed");
        }).settle(before));
        assertEquals(20, before.getPot());
        assertEquals(GamePhase.SHOWDOWN, before.getPhase());
    }

    @Test
    void safeLongTotalIsSplitWithoutOverflow() {
        long starting = Long.MAX_VALUE / 6;
        GameConfig config = new GameConfig(starting, 1, 2);
        List<Card> cards = List.of(FoundationFixtures.cards());
        List<PlayerState> players = new ArrayList<>();
        for (int seat = 0; seat < 6; seat++) {
            Player player = new Player("p" + seat, seat, PlayerType.HUMAN, 0);
            int firstHoleIndex = FIXTURE_BOARD_SIZE + seat * CARDS_PER_SEAT;
            List<Card> holeCards = cards.subList(firstHoleIndex, firstHoleIndex + CARDS_PER_SEAT);
            PlayerState allIn = new PlayerState(player, PlayerStatus.ALL_IN, holeCards,
                    0, starting);
            players.add(allIn);
        }
        GameState before = new GameState(
                new HandContext(config, "large", new HandPositions(0, 1, 2)),
                players,
                new BoardState(cards.subList(0, 5), List.of()),
                new RoundState(GamePhase.SHOWDOWN, java.util.Optional.empty(),
                        new BettingProgress(0, 2, Set.of(), Set.of())),
                new BettingHistory());
        Settlement paid = new PotSettlement((a, b) -> 0).settle(before);
        assertEquals(starting * 6, paid.getState().getTotalChips());
        assertTrue(paid.getState().getPlayers().stream()
                .allMatch(p -> p.getChipStack() == starting));
    }

    @Test
    void orphanedSidePotIsAwardedThroughTheLowerEligiblePot() {
        GameState before = table(new long[]{10, 10, 20, 20, 0, 0}, Set.of(0, 1));
        Settlement paid = new PotSettlement((first, second) -> 0).settle(before);
        assertEquals(30, paid.getPayouts().get("p0"));
        assertEquals(30, paid.getPayouts().get("p1"));
        assertEquals(60, before.getPot());
        assertEquals(0, paid.getState().getPot());
    }

    @Test
    void rejectsSidePotWhenItsOnlyClaimantMucks() {
        GameState before = table(new long[]{10, 20, 20, 0, 0, 0}, Set.of(0, 1));
        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> new PotSettlement().settle(before, Set.of("p1")));
        assertEquals("A pot must have a remaining claimant.", failure.getMessage());
        assertEquals(GamePhase.SHOWDOWN, before.getPhase());
        assertEquals(50L, before.getPot());
        assertEquals(6000L, before.getTotalChips());
    }

    @Test
    void aMuckLeavesTheSoleClaimantsAwardCountedAsContested() {
        GameState before = table(new long[]{10, 10, 0, 0, 0, 0}, Set.of(0, 1));
        PotSettlement service = new PotSettlement((first, second) -> {
            throw new AssertionError("A sole claimant requires no comparison.");
        });

        Settlement paid = service.settle(before, Set.of("p1"));

        assertEquals(List.of(Map.of("p0", 20L)), paid.getPots());
        assertEquals(20L, paid.getContestedPayouts().get("p0"));
        assertEquals(0L, paid.getContestedPayouts().get("p1"));
    }

    @Test
    void laterStrongerContenderReplacesTheEarlierWinner() {
        Settlement paid = new PotSettlement((a, b) -> Integer.compare(seat(a), seat(b)))
                .settle(table(new long[]{10, 10, 0, 0, 0, 0}, Set.of(0, 1)));
        assertEquals(0L, paid.getPayouts().get("p0"));
        assertEquals(20L, paid.getPayouts().get("p1"));
    }

    @Test
    void oddChipOrderWrapsAcrossNonAdjacentTiedSeats() {
        GameState before = withDealer(table(new long[]{5, 0, 0, 5, 5, 0}, Set.of(0, 3)), 2);
        Settlement paid = new PotSettlement((a, b) -> 0).settle(before);
        assertEquals(7L, paid.getPayouts().get("p0"));
        assertEquals(8L, paid.getPayouts().get("p3"));
    }

    @Test
    void rejectsPendingDecisionsRaiseRightsNoContendersAndEarlyContestedBoard() {
        GameState base = table(new long[]{10, 10, 0, 0, 0, 0}, Set.of(0, 1));
        PotSettlement service = new PotSettlement();
        for (int kind = 0; kind < 3; kind++) {
            Set<String> pending = kind == 0 ? Set.of("p0") : Set.of();
            Set<String> raising = kind == 1 ? Set.of("p0") : Set.of();
            GameState invalid = new GameState(
                    new HandContext(base.getConfig(), "early", base.getPositions()),
                    base.getPlayerStates(),
                    new BoardState(List.of(), List.of()),
                    new RoundState(GamePhase.PREFLOP,
                            kind == 0 ? java.util.Optional.of("p0") : java.util.Optional.empty(),
                            new BettingProgress(0, 20, pending, raising)),
                    new BettingHistory());
            assertThrows(IllegalStateException.class, () -> service.settle(invalid));
        }
        assertThrows(IllegalStateException.class,
                () -> service.settle(table(new long[]{10, 10, 0, 0, 0, 0}, Set.of())));
    }

    private static int seat(List<Card> holding) {
        Card firstHoleCard = holding.get(FIXTURE_BOARD_SIZE);
        int rankIndex = firstHoleCard.getRank().ordinal();
        int suitIndex = firstHoleCard.getSuit().ordinal();
        int deckIndex = rankIndex + suitIndex * RANKS_PER_SUIT;
        int offsetAfterBoard = deckIndex - FIXTURE_BOARD_SIZE;
        return offsetAfterBoard / CARDS_PER_SEAT;
    }

    private static GameState withDealer(GameState state, int dealer) {
        return new GameState(
                new HandContext(state.getConfig(), state.getHandId(),
                        new SeatOrder(state.getPlayerStates()).positionsFor(dealer)),
                state.getPlayerStates(),
                new BoardState(state.getCommunityCards(), List.of()),
                new RoundState(state.getPhase(), java.util.Optional.empty(),
                        state.getBettingProgress()),
                new BettingHistory());
    }

    static GameState table(long[] contributions, Set<Integer> live) {
        List<Card> cards = List.of(FoundationFixtures.cards());
        List<PlayerState> players = new ArrayList<>();
        for (int seat = 0; seat < 6; seat++) {
            Player player = new Player("p" + seat, seat, PlayerType.HUMAN,
                    1000 - contributions[seat]);
            PlayerStatus status = live.contains(seat) ? PlayerStatus.ACTIVE : PlayerStatus.FOLDED;
            int firstHoleIndex = FIXTURE_BOARD_SIZE + seat * CARDS_PER_SEAT;
            List<Card> holeCards = cards.subList(firstHoleIndex, firstHoleIndex + CARDS_PER_SEAT);
            PlayerState dealt = new PlayerState(player, status, holeCards, 0, contributions[seat]);
            players.add(dealt);
        }
        return new GameState(
                new HandContext(new GameConfig(), "hand", new SeatOrder(players).positionsFor(0)),
                players,
                new BoardState(cards.subList(0, 5), List.of()),
                new RoundState(GamePhase.SHOWDOWN, java.util.Optional.empty(),
                        new BettingProgress(0, 20, Set.of(), Set.of())),
                new BettingHistory());
    }
}
