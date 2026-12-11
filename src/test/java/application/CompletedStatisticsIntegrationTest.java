package application;

import domain.model.StatsAction.Outcome;
import domain.model.BettingHistory;
import domain.model.BoardState;
import domain.model.HandContext;
import domain.model.AcceptedAction;
import domain.model.ResolvedAction;
import domain.model.StatsAction;
import domain.model.ActionRequest;
import domain.model.ActionType;
import domain.model.BettingEngine;
import domain.model.BettingResult;
import domain.model.BettingStreet;
import domain.model.Card;
import domain.model.Deck;
import domain.model.HandPositions;
import domain.model.PlayerType;
import domain.model.Rank;
import domain.model.Suit;
import domain.model.GameConfig;
import domain.model.GamePhase;
import domain.model.GameState;
import domain.model.Player;
import domain.model.PlayStats;
import domain.model.PlayerState;
import domain.model.PlayerStatus;
import domain.model.BettingProgress;
import domain.model.PotSettlement;
import domain.model.PreflopRaiseType;
import domain.model.ResolvedActionType;
import domain.model.RoundState;
import domain.model.Settlement;
import domain.model.Statistic;
import domain.model.StatsContext;
import java.util.List;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.Optional;
import java.util.Random;
import java.util.function.Supplier;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

@Tag("integration")
class CompletedStatisticsIntegrationTest {
    @Test
    void rejectingALaterPlayersCompletionKeepsOriginalCollectorsRetryable() {
        BettingEngine engine = new BettingEngine();
        GameState opening = headsUpHand();
        ActionRequest checkRequest = new ActionRequest("p0", ActionType.CHECK);
        BettingResult check = engine.apply(opening, checkRequest);
        GameState runout = check.getState();
        while (runout.getPhase() != GamePhase.SHOWDOWN) {
            runout = engine.advanceStreet(runout);
        }
        GameState showdown = runout;
        Settlement paid = new PotSettlement().settle(showdown);
        Map<String, PlayStats> collectors = collectorsFor(showdown);
        HandStatistics before = new HandStatistics(showdown.getHandId(), collectors);
        StatsContext context = new StatsContext(PreflopRaiseType.NONE, false, false, false);
        StatsAction fold = new StatsAction(Outcome.ACCEPTED,
                new ResolvedAction(BettingStreet.RIVER, ResolvedActionType.FOLD, 0), context);
        AcceptedAction contradictoryFold = new AcceptedAction(showdown.getHandId(), "p1",
                fold, 0, false);
        AcceptedAction openingCheck = check.getAcceptedAction();
        before.accept(openingCheck);
        before.accept(contradictoryFold);
        List<AcceptedAction> invalid = List.of(openingCheck, contradictoryFold);

        assertThrows(IllegalArgumentException.class, () -> {
            MatchStatistics unexpected = before.complete(showdown, paid, invalid);
            long completedHands = unexpected.snapshot().get("p1").getHandsPlayed();
            fail("Accepted the contradictory fold and completed " + completedHands + " hands.");
        });
        assertEquals(0, collectors.get("p0").getHandsPlayed());
        assertEquals(0, collectors.get("p1").getHandsPlayed());

        collectors.put("p1", pendingStatistics(showdown.getHandId(), true));
        HandStatistics corrected = new HandStatistics(showdown.getHandId(), collectors);
        MatchStatistics completed = corrected.complete(showdown, paid, List.of(openingCheck));
        assertEquals(1, completed.snapshot().get("p0").getHandsPlayed());
        assertEquals(1, completed.snapshot().get("p1").getHandsPlayed());
        assertEquals(0, collectors.get("p0").getHandsPlayed());
    }

    @Test
    void settlementCompletesOnceAndNextHandKeepsIdentityChipsAndTotals() {
        SetupSession session = session();
        assertTrue(session.getStatistics().isEmpty());
        assertThrows(IllegalStateException.class, session::settleHand);
        FundedTableFixture.open(session, 6);
        List<String> ids = view(session).getPlayers().stream().map(p -> p.getId())
                .collect(java.util.stream.Collectors.toList());
        assertEquals(0, session.getStatistics().get(ids.get(0)).getHandsPlayed());
        assertThrows(IllegalStateException.class, session::settleHand);
        session.revealCards();
        assertThrows(IllegalStateException.class, session::nextHand);
        assertTrue(view(session).getHoleCards().isEmpty());
        for (int i = 0; i < 5; i++) act(session, ActionType.FOLD);
        Map<String, StatisticsView> pending = session.getStatistics();
        HandCompletion preview = session.prepareHandCompletion();
        HandCompletion.AccountChange bigBlind = preview.getAccounts().get("fixture-account-2");
        Map<Statistic, Long> counts = bigBlind.getStatistics().getCounts();
        assertEquals(100_010L, bigBlind.getBalanceAfter());
        assertEquals(1L, counts.get(Statistic.HANDS));
        assertEquals(0L, counts.get(Statistic.VPIP));
        assertEquals(0L, counts.get(Statistic.SHOWDOWN_PAYOUT));
        assertEquals(0, session.getStatistics().get(ids.get(2)).getHandsPlayed());
        assertEquals(30L, view(session).getPot());

        session.revealCards();
        assertEquals(2, view(session).getHoleCards().size());
        Settlement paid = session.settleHand();
        assertSame(paid, session.getSettlement().orElseThrow());
        assertTrue(view(session).getHoleCards().isEmpty());
        assertEquals(GamePhase.COMPLETION, view(session).getPhase());
        assertEquals(0, view(session).getPot());
        assertEquals(1010, view(session).getPlayers().get(2).getChipStack());
        assertEquals(10L, paid.getRefunds().get(ids.get(2)));
        assertEquals(20L, paid.getPayouts().get(ids.get(2)));
        assertEquals(0, pending.get(ids.get(0)).getHandsPlayed());
        for (StatisticsView stats : session.getStatistics().values()) {
            assertEquals(1, stats.getHandsPlayed());
            assertEquals(0, stats.getRates().get(0).orElseThrow());
            assertTrue(stats.getRates().get(9).isEmpty());
        }
        assertThrows(IllegalStateException.class, session::settleHand);
        Map<String, StatisticsView> first = session.getStatistics();
        String hand = view(session).getHandId();
        session.revealCards();
        session.nextHand();
        assertEquals(view(session).getCurrentActorSeat(), view(session).getViewerSeat());
        assertNotEquals(hand, view(session).getHandId());
        assertEquals(ids, view(session).getPlayers().stream().map(p -> p.getId())
                .collect(java.util.stream.Collectors.toList()));
        assertEquals(1, view(session).getPositions().getDealerSeat());
        assertEquals(40, view(session).getRemainingCardCount());
        assertTrue(view(session).getHoleCards().isEmpty());
        assertTrue(session.getAcceptedActions().isEmpty());
        assertTrue(session.getSettlement().isEmpty());
        assertEquals(1, session.getStatistics().get(ids.get(0)).getHandsPlayed());
        for (int i = 0; i < 5; i++) act(session, ActionType.FOLD);
        session.settleHand();
        assertEquals(2, session.getStatistics().get(ids.get(0)).getHandsPlayed());
        assertEquals(1, first.get(ids.get(0)).getHandsPlayed());
        assertThrows(UnsupportedOperationException.class, () -> first.clear());
        FundedTableFixture.open(session, 6);
        assertTrue(session.getStatistics().values().stream()
                .allMatch(s -> s.getHandsPlayed() == 0));
    }

    @Test
    void showdownRequiresFlopParticipationBeforeRecordingAnyTotals() {
        GameState beforeFlop = headsUpHand();
        SetupSession session = FundedTableFixture.at(beforeFlop);
        act(session, ActionType.CHECK);
        Settlement paid = session.settleHand();

        Map<String, PlayStats> collectors = collectorsFor(beforeFlop);
        HandStatistics pending = new HandStatistics(beforeFlop.getHandId(), collectors);
        Supplier<MatchStatistics> completeBeforeFlop =
                () -> pending.complete(beforeFlop, paid, List.of());
        assertThrows(IllegalArgumentException.class, completeBeforeFlop::get);
        assertTrue(collectors.values().stream().allMatch(stats -> stats.getHandsPlayed() == 0));
    }

    private static Map<String, PlayStats> collectorsFor(GameState hand) {
        Map<String, PlayStats> collectors = new LinkedHashMap<>();
        for (PlayerState player : hand.getPlayerStates()) {
            String id = player.getPlayer().getId();
            boolean dealtIn = !player.getHoleCards().isEmpty();
            collectors.put(id, pendingStatistics(hand.getHandId(), dealtIn));
        }
        return collectors;
    }

    private static PlayStats pendingStatistics(String handId, boolean dealtIn) {
        PlayStats stats = new PlayStats();
        stats.beginHand(handId, dealtIn);
        return stats;
    }

    @Test
    void realShowdownCountsCallsSeeingFlopAndTiedPayouts() {
        SetupSession session = session();
        FundedTableFixture.open(session, 6);
        for (int i = 0; i < 5; i++) act(session, ActionType.CALL);
        act(session, ActionType.CHECK);
        for (int i = 0; i < 18; i++) act(session, ActionType.CHECK);
        assertTrue(session.getStatistics().values().stream()
                .allMatch(s -> s.getHandsPlayed() == 0));
        session.settleHand();
        for (int seat = 0; seat < 6; seat++) {
            StatisticsView stats =
                    session.getStatistics().get(view(session).getPlayers().get(seat).getId());
            assertEquals(1, stats.getHandsPlayed());
            assertEquals(seat == 2 ? 0 : 100, stats.getRates().get(0).orElseThrow());
            assertEquals(100, stats.getRates().get(8).orElseThrow());
            // No-op shuffle yields a shared board flush, so everyone receives a split pot.
            assertEquals(100, stats.getRates().get(9).orElseThrow());
        }
        assertEquals(6000, view(session).getPlayers().stream()
                .mapToLong(p -> p.getChipStack()).sum());
    }

    @Test
    void preflopAndPostflopFoldersHaveDifferentFlopParticipation() {
        SetupSession session = session();
        FundedTableFixture.open(session, 6);
        act(session, ActionType.FOLD); // seat3 never sees flop.
        for (int i = 0; i < 4; i++) act(session, ActionType.CALL);
        act(session, ActionType.CHECK);
        for (int i = 0; i < 4; i++) act(session, ActionType.FOLD);
        session.settleHand();
        StatisticsView pre = session.getStatistics().get(view(session).getPlayers().get(3).getId());
        StatisticsView post =
                session.getStatistics().get(view(session).getPlayers().get(1).getId());
        assertTrue(pre.getRates().get(8).isEmpty());
        assertEquals(0, post.getRates().get(8).orElseThrow());
        assertEquals(1, post.getHandsPlayed());
        assertTrue(post.getRates().get(9).isEmpty());
    }

    @Test
    void headsUpWinEliminatesTheLoserAndCompletesOnlyDealtPlayers() {
        domain.model.GameState hand = headsUpHand();
        SetupSession session = FundedTableFixture.at(hand);
        act(session, ActionType.CHECK);
        session.settleHand();
        assertEquals(List.of("p0"), session.getResult().orElseThrow().getWinnerIds());
        assertEquals(6000, view(session).getPlayers().get(0).getChipStack());
        assertEquals(domain.model.PlayerStatus.ELIMINATED, view(session).getStatuses().get(1));
        assertTrue(view(session).getHoleCards().isEmpty());
        assertEquals(1, session.getStatistics().get("p0").getHandsPlayed());
        assertEquals(1, session.getStatistics().get("p1").getHandsPlayed());
        assertEquals(0, session.getStatistics().get("p2").getHandsPlayed());
        assertEquals(100, session.getStatistics().get("p0").getRates().get(9).orElseThrow());
        assertEquals(0, session.getStatistics().get("p1").getRates().get(9).orElseThrow());
        assertEquals(20L, session.getSettlement().orElseThrow().getPayouts().get("p0"));
    }

    @Test
    void anAllInDepartureRemainsEligibleForTheHandPayout() {
        GameState hand = allInClosingHand();
        SetupSession session = FundedTableFixture.at(hand);
        session.quit("p0");
        act(session, ActionType.CALL);
        assertEquals(List.of("p0"), session.getResult().orElseThrow().getWinnerIds());
        session.settleHand();
        assertEquals(6000, view(session).getPlayers().get(0).getChipStack());
        assertEquals(List.of("p0"), session.getResult().orElseThrow().getWinnerIds());
    }

    @Test
    void aPaidHandWinnerRetainsTheResultAfterLeaving() {
        GameState hand = headsUpHand();
        SetupSession session = FundedTableFixture.at(hand);
        act(session, ActionType.CHECK);
        session.settleHand();
        assertEquals(6000, view(session).getPlayers().get(0).getChipStack());
        session.quit("p0");
        assertEquals(List.of("p0"), session.getResult().orElseThrow().getWinnerIds());
        assertEquals(6000, view(session).getPlayers().get(0).getChipStack());
        SetupSession nextTable = session();
        FundedTableFixture.open(nextTable, 6);
        assertTrue(nextTable.getSettlement().isEmpty());
        assertFalse(nextTable.hasDeparted("p0"));
    }

    private static GameState allInClosingHand() {
        GameState hand = headsUpHand();
        List<PlayerState> players = new ArrayList<>(hand.getPlayerStates());
        Player first = players.get(0).getPlayer();
        Player second = players.get(1).getPlayer();
        Player allIn = first.withChipStack(0);
        PlayerState shover = new PlayerState(allIn, PlayerStatus.ALL_IN,
                players.get(0).getHoleCards(), 3000, 3000);
        players.set(0, shover);

        Player facingRaise = second.withChipStack(2990);
        PlayerState caller = new PlayerState(facingRaise, PlayerStatus.ACTIVE,
                players.get(1).getHoleCards(), 10, 10);
        players.set(1, caller);
        return new GameState(
                new HandContext(hand.getConfig(), hand.getHandId(), hand.getPositions()),
                players,
                new BoardState(hand.getCommunityCards(), hand.getRemainingDeck()),
                new RoundState(hand.getPhase(), Optional.of("p1"),
                        new BettingProgress(3000, 20, Set.of("p1"), Set.of())),
                new BettingHistory());
    }

    private static GameState headsUpHand() {
        return headsUpHand(new GameConfig());
    }

    private static GameState headsUpHand(GameConfig config) {
        List<Card> deck = new ArrayList<>(new Deck().deal(52));
        List<Card> first = List.of(new Card(Rank.ACE, Suit.CLUBS),
                new Card(Rank.ACE, Suit.DIAMONDS));
        List<Card> second = List.of(new Card(Rank.KING, Suit.CLUBS),
                new Card(Rank.QUEEN, Suit.HEARTS));
        deck.removeAll(first);
        deck.removeAll(second);
        List<PlayerState> players = headsUpPlayers(config, first, second);

        // Board after burns is 3C 4C 5C 7C 9C; p0's AC makes the stronger flush.
        HandContext hand = new HandContext(config, "last", new HandPositions(0, 0, 1));
        BoardState board = new BoardState(List.of(), deck);
        BettingProgress bets = new BettingProgress(10, 20, Set.of("p0"), Set.of());
        RoundState round = new RoundState(GamePhase.PREFLOP, Optional.of("p0"), bets);
        return new GameState(hand, players, board, round, new BettingHistory());
    }

    private static List<PlayerState> headsUpPlayers(GameConfig config, List<Card> first,
            List<Card> second) {
        List<PlayerState> players = new ArrayList<>();
        for (int seat = 0; seat < 6; seat++) {
            long stack = seat == 0 ? config.getInitialTotalChips() - 20 : 0;
            Player player = new Player("p" + seat, seat, PlayerType.HUMAN, stack);
            PlayerState participant;
            if (seat == 0) {
                participant = new PlayerState(player, PlayerStatus.ACTIVE, first, 10, 10);
            } else if (seat == 1) {
                participant = new PlayerState(player, PlayerStatus.ALL_IN, second, 10, 10);
            } else {
                participant = new PlayerState(player, PlayerStatus.ELIMINATED, List.of(), 0, 0);
            }
            players.add(participant);
        }
        return players;
    }

    private static SetupSession session() {
        Random dealer = new Random() {
            private static final long serialVersionUID = 1L;
            @Override public int nextInt(int bound) {
                return 0;
            }
        };
        Random deck = new Random() {
            private static final long serialVersionUID = 1L;
            @Override public int nextInt(int bound) {
                return bound - 1;
            }
        };
        return FundedTableFixture.session(new GameConfig(), dealer, deck);
    }

    private static SetupView view(SetupSession session) {
        return session.getView().orElseThrow();
    }
    private static void act(SetupSession session, ActionType type) {
        SetupView before = view(session);
        session.submitAction(new ActionRequest(before.getPlayers()
                .get(before.getCurrentActorSeat()).getId(), type));
    }
}
