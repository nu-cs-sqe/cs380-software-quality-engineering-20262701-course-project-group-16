package application;

import domain.model.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

@Tag("integration")
class ShortBlindIntegrationTest {
    private static NextHand dealer() {
        return new NextHand(new InitialDeal(new Random(1))::deal);
    }

    @Test
    void headsUpPlayerCanActuallyCallAShortBigBlind() {
        GameState paid = completed(0, 15, 0, 0, 5985, 0, 0);
        GameState state = dealer().dealNextRoster(paid, paid.getPlayers());
        BettingResult accepted = new BettingEngine().apply(state,
                new ActionRequest("p3", ActionType.CALL));
        assertEquals(5, accepted.getAcceptedAction().getChipsAdded());
        assertTrue(accepted.getState().getCurrentActorId().isEmpty());
    }

    @Test
    void multiwayShortBigBlindKeepsTheFullMinimumCall() {
        GameState paid = completed(5, 5885, 100, 15, 0, 0, 0);
        GameState state = dealer().dealNextRoster(paid, paid.getPlayers());
        assertEquals(20, state.getCurrentBet());

        SetupSession session = FundedTableFixture.at(state);
        ReviewedHand review = session.beginReview(false, false);
        Map<String, Long> stacksAtDeal = session.getOpeningStacks();
        Map<String, String> openingStacks = Map.of(
                "p0", "5885", "p1", "100", "p2", "15", "p3", "0", "p4", "0", "p5", "0");
        assertEquals(15L, stacksAtDeal.get("p2"));
        assertThrows(UnsupportedOperationException.class, () -> stacksAtDeal.put("p2", 0L));
        assertEquals(openingStacks, review.events().get(0).get("stacks"));
        assertEquals("15", review.events().get(2).get("amount"));

        BettingResult accepted = new BettingEngine().apply(state,
                new ActionRequest("p0", ActionType.CALL));
        assertEquals(20, accepted.getAcceptedAction().getChipsAdded());
    }

    @Test
    void foldingClosesTheMatchedLoneActiveDecisionBeforeAnEligibleSidePotCanBeLost() {
        List<Card> cards = new Deck().deal(52);
        List<PlayerState> players = new ArrayList<>();
        long[] remainingStacks = {5940, 15, 0, 0, 0, 0};
        long[] commitments = {20, 20, 5, 0, 0, 0};
        for (int seat = 0; seat < 6; seat++) {
            Player player = new Player("p" + seat, seat, PlayerType.HUMAN, remainingStacks[seat]);
            PlayerStatus status = PlayerStatus.ELIMINATED;
            List<Card> holes = List.of();
            if (seat < 3) {
                status = seat == 2 ? PlayerStatus.ALL_IN : PlayerStatus.ACTIVE;
                int firstCard = 3 + seat * 2;
                holes = cards.subList(firstCard, firstCard + 2);
            }
            players.add(new PlayerState(player, status, holes, 0, commitments[seat]));
        }
        GameState before = new GameState(
                new HandContext(new GameConfig(), "short", new HandPositions(0, 1, 2)),
                players,
                new BoardState(cards.subList(0, 3), cards.subList(9, 52)),
                new RoundState(GamePhase.FLOP, java.util.Optional.of("p1"),
                        new BettingProgress(0, 20, Set.of("p0", "p1"), Set.of("p0", "p1"))),
                new BettingHistory());
        BettingEngine engine = new BettingEngine();
        GameState after = engine.apply(before, new ActionRequest("p1", ActionType.FOLD)).getState();
        assertTrue(after.getCurrentActorId().isEmpty());
        while (after.getPhase() != GamePhase.SHOWDOWN) {
            after = engine.advanceStreet(after);
        }
        Settlement paid = new PotSettlement().settle(after);
        assertEquals(2, paid.getPots().size());
        assertEquals(15L, paid.getPots().get(0).values().stream().mapToLong(Long::longValue).sum());
        assertEquals(Map.of("p0", 30L), paid.getPots().get(1));
        assertEquals(0L, paid.getPayouts().get("p1"));
        assertEquals(6000, paid.getState().getTotalChips());
    }

    private static GameState completed(int dealer, long... stacks) {
        List<PlayerState> players = new ArrayList<>();
        for (int seat = 0; seat < 6; seat++) players.add(new PlayerState(
                new Player("p" + seat, seat, PlayerType.HUMAN, stacks[seat]),
                stacks[seat] == 0 ? PlayerStatus.ELIMINATED : PlayerStatus.ACTIVE, List.of(),
                    0, 0));
        return new GameState(
                new HandContext(new GameConfig(), "old",
                        new HandPositions(dealer, (dealer + 1) % 6, (dealer + 2) % 6)),
                players,
                new BoardState(List.of(), List.of()),
                new RoundState(GamePhase.COMPLETION, java.util.Optional.empty(),
                        new BettingProgress(0, 20, Set.of(), Set.of())),
                new BettingHistory());
    }
}
