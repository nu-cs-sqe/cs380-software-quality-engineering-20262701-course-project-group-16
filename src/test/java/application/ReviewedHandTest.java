package application;

import domain.model.BettingHistory;
import domain.model.BoardState;
import domain.model.HandContext;
import domain.model.AcceptedAction;
import domain.model.ActionRequest;
import domain.model.ActionType;
import domain.model.BettingEngine;
import domain.model.BettingProgress;
import domain.model.BettingResult;
import domain.model.Card;
import domain.model.Deck;
import domain.model.GameConfig;
import domain.model.GamePhase;
import domain.model.GameState;
import domain.model.HandPositions;
import domain.model.Player;
import domain.model.PlayerState;
import domain.model.PlayerStatus;
import domain.model.PlayerType;
import domain.model.PokerHandEvaluator;
import domain.model.PotSettlement;
import domain.model.Rank;
import domain.model.ResolvedActionType;
import domain.model.RoundState;
import domain.model.Settlement;
import domain.model.ShowdownResult;
import domain.model.Suit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("integration")
class ReviewedHandTest {
    private static final int PASSIVE_ACTION_LIMIT = 4 * GameConfig.SEAT_COUNT;
    private static final long DEALER_SEED = 17;
    private static final long WRAPPING_DEALER_SEED = 7;
    private static final long DECK_SEED = 42;
    private static final long FIVE_WAY_POT = 100;

    @Test
    void foldAndShowRequiresReviewAndReturnsTheAcceptedFold() {
        SetupSession session = new SetupSession();
        FundedTableFixture.open(session, GameConfig.SEAT_COUNT);
        String folder = current(session);
        assertThrows(IllegalStateException.class, () -> session.foldAndShow(folder));
        assertTrue(session.getAcceptedActions().isEmpty());

        ReviewedHand review = session.beginReview(true, false);
        assertThrows(IllegalStateException.class, () -> session.beginReview(false, true));
        AcceptedAction fold = session.foldAndShow(folder);
        assertEquals(ResolvedActionType.FOLD, fold.getType());
        assertEquals(folder, fold.getPlayerId());
        assertEquals(List.of(fold), session.getAcceptedActions());
        assertEquals(review.ownerCards(folder), review.shown().get(folder));
    }

    @Test
    void reviewStartsOnlyBeforeTheFirstAcceptedDecision() {
        SetupSession session = fixedDeal();
        session.submitAction(new ActionRequest(current(session), ActionType.CALL));
        String actor = current(session);
        assertThrows(IllegalStateException.class, () -> session.beginReview(false, false));
        assertEquals(actor, current(session));
        assertEquals(1, session.getAcceptedActions().size());
    }

    @Test
    void openingJournalLabelsPositionsClockwiseAcrossTheLastPhysicalSeat() {
        Random dealer = new Random(WRAPPING_DEALER_SEED);
        Random deck = new Random(DECK_SEED);
        GameInitializer initializer = new GameInitializer(new GameConfig(), dealer, deck);
        SetupSession session = new SetupSession(initializer);
        FundedTableFixture.open(session, 6);
        SetupView opening = session.getView().orElseThrow();
        assertEquals(4, opening.getPositions().getDealerSeat());

        ReviewedHand review = session.beginReview(false, false);
        List<Player> players = opening.getPlayers();
        Map<String, String> positions = Map.of(
                players.get(0).getId(), "BB", players.get(1).getId(), "UTG",
                players.get(2).getId(), "HJ", players.get(3).getId(), "CO",
                players.get(4).getId(), "BTN", players.get(5).getId(), "SB");
        assertEquals(positions, review.events().get(0).get("positions"));
    }

    @Test
    void theShowdownPromptIdentifiesSeatsIneligibleToChoose() {
        SetupSession session = new SetupSession();
        FundedTableFixture.open(session, 1);
        ReviewedHand review = session.beginReview(false, false);
        String bot = session.getView().orElseThrow().getPlayers().get(1).getId();
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> review.showCards(bot));
        assertEquals("Choose a dealt human seat.", error.getMessage());
    }

    @Test
    void headsUpButtonOnTheFinalSeatPlacesTheBigBlindAcrossTheGap() {
        List<PlayerState> seats = new ArrayList<>();
        for (int seat = 0; seat < 6; seat++) {
            seats.add(seat(seat, 0, 0, PlayerStatus.ELIMINATED, List.of()));
        }
        List<Card> buttonCards = pair(Rank.KING, Suit.HEARTS, Suit.SPADES);
        List<Card> blindCards = pair(Rank.QUEEN, Suit.CLUBS, Suit.DIAMONDS);
        seats.set(5, seat(5, 2990, 10, PlayerStatus.ACTIVE, buttonCards));
        seats.set(1, seat(1, 2980, 20, PlayerStatus.ACTIVE, blindCards));
        Set<String> pending = Set.of("p5", "p1");
        GameState opening = new GameState(
                new HandContext(new GameConfig(), "sparse", new HandPositions(5, 5, 1)),
                seats,
                new BoardState(List.of(), List.of()),
                new RoundState(GamePhase.PREFLOP, Optional.of("p5"),
                        new BettingProgress(20, 20, pending, pending)),
                new BettingHistory());

        ReviewedHand review = reviewOf(opening);

        assertEquals(Map.of("p5", "BTN/SB", "p1", "BB"), review.events().get(0).get("positions"));
    }

    @Test
    void royalBoardTiesTheMainAndSidePotsAfterAllLiveHandsAreExposed() {
        List<Card> deck = new ArrayList<>(new Deck().deal(52));
        List<Card> board = List.of(new Card(Rank.TEN, Suit.HEARTS),
                new Card(Rank.JACK, Suit.HEARTS), new Card(Rank.QUEEN, Suit.HEARTS),
                new Card(Rank.KING, Suit.HEARTS), new Card(Rank.ACE, Suit.HEARTS));
        deck.removeAll(board);
        List<PlayerState> seats = new ArrayList<>();
        seats.add(seat(0, 0, 100, PlayerStatus.ALL_IN, deck.subList(0, 2)));
        seats.add(seat(1, 0, 200, PlayerStatus.ALL_IN, deck.subList(2, 4)));
        seats.add(seat(2, 5700, 0, PlayerStatus.ACTIVE, deck.subList(4, 6)));
        for (int i = 3; i < 6; i++) {
            seats.add(seat(i, 0, 0, PlayerStatus.ELIMINATED, List.of()));
        }
        List<Card> runout = List.of(deck.get(6), board.get(0), board.get(1), board.get(2),
                deck.get(7), board.get(3), deck.get(8), board.get(4));
        GameState before = new GameState(
                new HandContext(new GameConfig(), "split", new HandPositions(0, 1, 2)),
                seats,
                new BoardState(List.of(), runout),
                new RoundState(GamePhase.PREFLOP, Optional.of("p2"),
                        new BettingProgress(200, 100, Set.of("p2"), Set.of())),
                new BettingHistory());
        ReviewedHand review = reviewOf(before);
        assertTrue(review.shown().isEmpty());
        assertEquals(Map.of("p0", "BTN", "p1", "SB", "p2", "BB"),
                review.events().get(0).get("positions"));
        BettingEngine engine = new BettingEngine();
        BettingResult call = engine.apply(before, new ActionRequest("p2", ActionType.CALL));
        GameState finalHand = call.getState();
        while (finalHand.getPhase() != GamePhase.SHOWDOWN) {
            finalHand = engine.advanceStreet(finalHand);
        }
        review.accepted(call.getAcceptedAction(), false);
        review.advance(finalHand, true);
        assertEquals(3, review.shown().size());
        assertFalse(review.immediate());
        assertEquals(Map.of("from", 0, "shown", review.shown()), review.runout());
        assertEquals(true, review.events().get(1).get("allIn"));
        assertThrows(IllegalArgumentException.class, () -> review.muckCards("p0"));
        Settlement paid = new PotSettlement().settle(finalHand, review.withdrawnClaims());
        review.paid(paid);
        assertEquals(List.of(Map.of("p0", 100L, "p1", 100L, "p2", 100L),
                Map.of("p1", 100L, "p2", 100L)), paid.getPots());
        assertEquals(Map.of("p0", board, "p1", board, "p2", board), review.winningCards());
        assertEquals(100L, paid.getPayouts().get("p0"));
        assertEquals(200L, paid.getPayouts().get("p1"));
        assertEquals(200L, paid.getPayouts().get("p2"));
        assertEquals(Map.of("p0", "STRAIGHT_FLUSH", "p1", "STRAIGHT_FLUSH",
                "p2", "STRAIGHT_FLUSH"), review.categories());
        assertEquals(List.of(Map.of("p0", "100", "p1", "100", "p2", "100"),
                Map.of("p1", "100", "p2", "100")), lastEvent(review).get("pots"));
        assertEquals(Map.of("p0", "0", "p1", "0", "p2", "0", "p3", "0", "p4", "0", "p5", "0"),
                lastEvent(review).get("refunds"));
        assertEquals(List.of("p0", "p1", "p2"), review.events().get(0).get("dealt"));

        Map<String, Long> openingStacks = TableRoster.startingStacks(before);
        ReviewedHand openedAtShowdown = new ReviewedHand(finalHand, openingStacks, Set.of());
        assertEquals(review.shown(), openedAtShowdown.shown());
        assertEquals("SHOWDOWN", lastEvent(openedAtShowdown).get("kind"));
        assertTrue(openedAtShowdown.nextToShow().isEmpty());
    }

    private static ReviewedHand reviewOf(GameState opening) {
        Map<String, Long> openingStacks = TableRoster.startingStacks(opening);
        return new ReviewedHand(opening, openingStacks, Set.of());
    }

    @Test
    void optionalFoldedCardsStayDeadAndPrivateUntilTheChosenTime() {
        SetupSession session = new SetupSession();
        FundedTableFixture.open(session, 6);
        ReviewedHand review = session.beginReview(false, false);
        String folder = current(session);
        assertTrue(review.disclosure(folder).isEmpty());
        session.submitAction(new ActionRequest(folder, ActionType.FOLD));
        assertEquals(Optional.of(ReviewedHand.Disclosure.DEFERRED), review.disclosure(folder));
        session.showCards(folder);
        assertTrue(review.shown().isEmpty());
        List<Map<String, Object>> earlier = review.events();
        while (session.getResult().isEmpty()) {
            session.submitAction(new ActionRequest(current(session), ActionType.FOLD));
        }
        assertEquals(review.ownerCards(folder), review.shown().get(folder));
        assertFalse(review.showAfterHand(folder));
        assertTrue(earlier.stream().noneMatch(event -> event.containsKey("cards")));
        Settlement paid = session.settleHand();
        assertEquals(0L, paid.getPayouts().get(folder));
        assertFalse(review.categories().containsKey(folder));
    }

    private static String current(SetupSession session) {
        SetupView view = session.getView().orElseThrow();
        return view.getPlayers().get(view.getCurrentActorSeat()).getId();
    }

    @Test
    void strongerMuckedHandReceivesNothingFromThePot() {
        SetupSession session = fixedDeal();
        ReviewedHand review = session.beginReview(false, false);
        String folder = foldCurrentPlayer(session);
        playToShowdown(session, review);
        assertTrue(session.getResult().isEmpty());
        assertThrows(IllegalStateException.class, session::settleHand);
        String claimant = review.nextToShow().orElseThrow();
        assertEquals(Optional.of(ReviewedHand.Disclosure.REQUIRED), review.disclosure(claimant));

        Set<String> mucked = showFirstAndMuckOthers(session, review, claimant);
        List<Card> board = session.getView().orElseThrow().getCommunityCards();
        PokerHandEvaluator evaluator = new PokerHandEvaluator();
        assertTrue(mucked.stream().anyMatch(id -> evaluator.compare(
                holding(board, review.ownerCards(id)), holding(board, review.ownerCards(claimant)))
                > 0), "This deal must have a stronger hand among the mucked hands");
        assertEquals(Set.of(folder), review.folded());
        assertEquals(4, mucked.size());
        assertEquals(List.of(claimant), session.getResult().orElseThrow().getWinnerIds());
        List<Map<String, Object>> closedShowdown = review.events();
        for (String id : mucked) {
            assertTrue(review.disclosure(id).isEmpty());
            assertThrows(IllegalArgumentException.class, () -> session.showCards(id));
        }
        assertEquals(closedShowdown, review.events());

        Settlement paid = session.settleHand();
        assertEquals(List.of(Map.of(claimant, FIVE_WAY_POT)), paid.getPots());
        assertEquals(0L, paid.getPayouts().get(folder));
        mucked.forEach(id -> assertEquals(0L, paid.getPayouts().get(id)));
        assertEquals(Set.of(claimant), review.shown().keySet());
        assertEquals(Set.of(claimant), review.categories().keySet());
    }

    @Test
    void voluntaryDisclosureWaitsForSettlementPublication() {
        SetupSession session = fixedDeal();
        ReviewedHand review = session.beginReview(false, false);
        String folder = foldCurrentPlayer(session);
        playToShowdown(session, review);
        String claimant = review.nextToShow().orElseThrow();
        List<Map<String, Object>> beforeChoices = review.events();
        assertThrows(IllegalStateException.class, () -> session.quit(claimant));
        assertFalse(session.hasDeparted(claimant));
        assertEquals(beforeChoices, review.events());

        showFirstAndMuckOthers(session, review, claimant);
        ShowdownResult result = session.getResult().orElseThrow();
        List<Map<String, Object>> beforePayment = review.events();
        PreparedSettlement prepared = session.prepareSettlement();
        assertThrows(IllegalStateException.class, () -> session.showCards(folder));
        assertThrows(IllegalStateException.class, () -> session.muckCards(folder));
        prepared.save();
        assertThrows(IllegalStateException.class, () -> session.showCards(folder));
        assertEquals(beforePayment, review.events());
        assertTrue(session.getSettlement().isEmpty());

        Settlement paid = session.publishSettlement(prepared);
        assertEquals("AWARD", lastEvent(review).get("kind"));
        assertFalse(review.shown().containsKey(folder));
        session.showCards(folder);
        assertSame(result, session.getResult().orElseThrow());
        assertSame(paid, session.getSettlement().orElseThrow());
        assertEquals(0L, paid.getPayouts().get(folder));
        assertEquals(Map.of("kind", "VOLUNTARILY_SHOWN", "street", GamePhase.SHOWDOWN,
                "playerId", folder, "cards", review.ownerCards(folder)), lastEvent(review));
        assertEquals(1, review.events().stream()
                .filter(event -> "AWARD".equals(event.get("kind"))).count());
    }

    @Test
    void historyStartsWithTheConfiguredBlindsAndDealsEachStreetOnce() {
        SetupSession session = fixedDeal();
        ReviewedHand review = session.beginReview(false, false);
        SetupView opening = session.getView().orElseThrow();
        int smallSeat = opening.getPositions().getSmallBlindSeat();
        int bigSeat = opening.getPositions().getBigBlindSeat();
        assertEquals(10L, opening.getSmallBlind());
        assertEquals(20L, opening.getBigBlind());
        List<Map<String, Object>> openingEvents = review.events();
        assertEquals(opening.getPositions().getDealerSeat(), openingEvents.get(0).get("dealer"));
        Map<String, String> stacks = new HashMap<>();
        opening.getPlayers().forEach(p -> stacks.put(p.getId(), "1000"));
        assertEquals(stacks, openingEvents.get(0).get("stacks"));
        String smallBlindId = opening.getPlayers().get(smallSeat).getId();
        String bigBlindId = opening.getPlayers().get(bigSeat).getId();
        assertEquals(Map.of("kind", "SMALL_BLIND", "street", GamePhase.PREFLOP,
                "playerId", smallBlindId, "amount", "10", "allIn", false),
                openingEvents.get(1));
        assertEquals(Map.of("kind", "BIG_BLIND", "street", GamePhase.PREFLOP,
                "playerId", bigBlindId, "amount", "20", "allIn", false),
                openingEvents.get(2));

        String caller = current(session);
        session.submitAction(new ActionRequest(caller, ActionType.CALL));
        assertEquals(Map.of("kind", "CALL", "street", GamePhase.PREFLOP,
                "playerId", caller, "target", "20", "amount", "20", "allIn", false),
                lastEvent(review));
        playToShowdown(session, review);
        assertEquals(3, openingEvents.size());
        List<Card> board = session.getView().orElseThrow().getCommunityCards();
        assertEquals(List.of(deal(GamePhase.FLOP, board.subList(0, 3)),
                deal(GamePhase.TURN, board.subList(0, 4)), deal(GamePhase.RIVER, board)),
                review.events().stream().filter(event -> "DEAL".equals(event.get("kind")))
                        .collect(Collectors.toList()));
        assertEquals(Map.of("kind", "SHOWDOWN", "street", GamePhase.SHOWDOWN), lastEvent(review));
        assertTrue(review.events().stream().noneMatch(event -> event.containsKey("cards")));
    }

    @Test
    void lastUnshownClaimantMayRevealTheWinningCategoryAfterPayment() {
        SetupSession session = fixedDeal();
        ReviewedHand review = session.beginReview(false, false);
        playToShowdown(session, review);
        for (int decision = 1; decision < GameConfig.SEAT_COUNT; decision++) {
            session.muckCards(review.nextToShow().orElseThrow());
        }
        String winner = session.getResult().orElseThrow().getWinnerIds().get(0);
        assertTrue(review.nextToShow().isEmpty());
        assertTrue(review.shown().isEmpty());
        assertEquals(ReviewedHand.Visibility.HIDDEN, review.visibility().get(winner));
        Set<String> withdrawnAtShowdown = review.withdrawnClaims();
        assertEquals(5, withdrawnAtShowdown.size());
        session.muckCards(winner);
        assertEquals(ReviewedHand.Visibility.MUCKED, review.visibility().get(winner));
        assertEquals(withdrawnAtShowdown, review.withdrawnClaims());
        List<Card> board = session.getView().orElseThrow().getCommunityCards();
        List<Card> holeCards = review.ownerCards(winner);
        String category = new PokerHandEvaluator().category(holding(board, holeCards));

        Settlement paid = session.settleHand();
        assertEquals(List.of(Map.of(winner, 120L)), paid.getPots());
        assertEquals(Map.of(), lastEvent(review).get("categories"));
        assertEquals(Optional.of(ReviewedHand.Disclosure.OPTIONAL), review.disclosure(winner));
        session.showCards(winner);
        assertEquals(Map.of(winner, category), review.categories());
        assertEquals(Map.of("kind", "VOLUNTARILY_SHOWN", "street", GamePhase.SHOWDOWN,
                "playerId", winner, "cards", holeCards, "category", category), lastEvent(review));
        assertSame(paid, session.getSettlement().orElseThrow());
    }

    @Test
    void automaticRiverShowsEachLiveHandInOrderAndStreetEventsArriveImmediately() {
        SetupSession session = fixedDeal();
        ReviewedHand review = session.beginReview(false, false, true);
        String folded = foldCurrentPlayer(session);
        for (int turn = 0; turn < PASSIVE_ACTION_LIMIT && session.getResult().isEmpty(); turn++) {
            GamePhase previous = phase(session);
            actPassively(session);
            if (phase(session) != previous && phase(session) != GamePhase.SHOWDOWN) {
                assertEquals(deal(phase(session), session.getView().orElseThrow()
                        .getCommunityCards()), lastEvent(review));
            }
        }
        assertTrue(session.getResult().isPresent());
        assertTrue(review.nextToShow().isEmpty());
        assertEquals(5, review.shown().size());
        assertFalse(review.shown().containsKey(folded));
        Set<String> winners = Set.copyOf(session.getResult().orElseThrow().getWinnerIds());
        Settlement paid = session.settleHand();
        assertEquals(0L, paid.getPayouts().get(folded));
        PokerHandEvaluator evaluator = new PokerHandEvaluator();
        List<Card> board = session.getView().orElseThrow().getCommunityCards();
        assertEquals(winners, review.categories().keySet());
        assertEquals(winners, review.winningCards().keySet());
        review.winningCards().forEach((id, best) -> {
            assertEquals(5, best.size());
            assertEquals(evaluator.winningCards(holding(board, review.shown().get(id))), best);
        });
    }

    @Test
    void lastRiverRaiserHasTheFirstShowdownDecision() {
        SetupSession session = fixedDeal();
        ReviewedHand review = session.beginReview(false, false);
        for (int turn = 0; turn < PASSIVE_ACTION_LIMIT && phase(session) != GamePhase.RIVER;
                turn++) {
            actPassively(session);
        }
        assertEquals(GamePhase.RIVER, phase(session));
        session.submitAction(new ActionRequest(current(session), ActionType.BET, 20));
        String raiser = current(session);
        session.submitAction(new ActionRequest(raiser, ActionType.RAISE, 40));
        playToShowdown(session, review);
        assertEquals(Optional.of(raiser), review.nextToShow());
        String other = session.getView().orElseThrow().getPlayers().stream()
                .map(Player::getId).filter(id -> !id.equals(raiser)).findFirst().orElseThrow();
        assertThrows(IllegalArgumentException.class, () -> session.showCards(other));
        assertTrue(review.shown().isEmpty());
    }

    @Test
    void muckCancelsADeferredVoluntaryShow() {
        SetupSession session = fixedDeal();
        ReviewedHand review = session.beginReview(false, false);
        String folder = foldCurrentPlayer(session);
        session.showCards(folder);
        assertTrue(review.showAfterHand(folder));
        session.muckCards(folder);
        assertFalse(review.showAfterHand(folder));
        assertTrue(review.withdrawnClaims().isEmpty());
        assertEquals(ReviewedHand.Visibility.MUCKED, review.visibility().get(folder));
        assertEquals(Map.of("kind", "MUCKED", "street", GamePhase.PREFLOP, "playerId", folder),
                lastEvent(review));
        List<Map<String, Object>> afterMuck = review.events();
        session.muckCards(folder);
        assertEquals(afterMuck, review.events());
        playToShowdown(session, review);
        showFirstAndMuckOthers(session, review, review.nextToShow().orElseThrow());
        assertFalse(review.shown().containsKey(folder));
        session.showCards(folder);
        assertEquals(review.ownerCards(folder), review.shown().get(folder));
        assertThrows(IllegalArgumentException.class, () -> session.muckCards(folder));
    }

    @Test
    void botPolicyControlsVoluntaryExposureWithoutChangingEligibility() {
        for (boolean show : List.of(false, true)) {
            SetupSession session = new SetupSession();
            FundedTableFixture.open(session, 1);
            ReviewedHand review = session.beginReview(false, show);
            while (session.getResult().isEmpty()) {
                session.submitAction(new ActionRequest(current(session), ActionType.FOLD));
                if (session.getResult().isEmpty()) {
                    assertTrue(review.shown().isEmpty());
                }
            }
            assertEquals(show ? 5 : 0, review.shown().size());
            assertEquals(5, review.folded().size());
            Settlement paid = session.settleHand();
            review.folded().forEach(id -> assertEquals(0L, paid.getPayouts().get(id)));
        }
    }

    @ParameterizedTest
    @CsvSource({"QUEEN,false", "KING,false", "ACE,false", "QUEEN,true"})
    void botTablesAWinnerOrTieAndMucksALosingHand(Rank botPair, boolean forceShow) {
        GameState river = headsUpRiver(botPair, PlayerType.HUMAN);
        SetupSession session = FundedTableFixture.at(river);
        ReviewedHand review = session.beginReview(false, forceShow);
        actPassively(session);
        actPassively(session);
        assertEquals(Optional.of("p1"), review.nextToShow());
        assertThrows(IllegalArgumentException.class, () -> session.showCards("p0"));
        assertThrows(IllegalArgumentException.class, () -> review.ownerCards("p0"));
        assertThrows(IllegalArgumentException.class, () -> review.showAfterHand("p0"));
        assertThrows(IllegalArgumentException.class, () -> review.ownerCards("p2"));

        int beforeDisclosure = review.events().size();
        session.showCards("p1");

        List<Map<String, Object>> events = review.events();
        assertEquals(beforeDisclosure + 2, events.size());
        Map<String, Object> humanShow = events.get(beforeDisclosure);
        assertEquals("p1", humanShow.get("playerId"));
        assertEquals("SHOWDOWN_REVEALED", humanShow.get("kind"));
        assertTrue(review.nextToShow().isEmpty());
        boolean botMucked = botPair == Rank.QUEEN && !forceShow;
        assertEquals(botMucked ? ReviewedHand.Visibility.MUCKED
                : ReviewedHand.Visibility.SHOWDOWN_REVEALED, review.visibility().get("p0"));
        assertEquals(botMucked ? "MUCKED" : "SHOWDOWN_REVEALED", lastEvent(review).get("kind"));
        assertEquals("p0", lastEvent(review).get("playerId"));
        assertEquals(botMucked ? Set.of("p1") : Set.of("p0", "p1"), review.shown().keySet());
        assertEquals(expectedHeadsUpPayout(botPair).keySet(),
                Set.copyOf(session.getResult().orElseThrow().getWinnerIds()));
        assertEquals(botMucked, session.getResult().orElseThrow().isUncontested());
        assertEquals(List.of(expectedHeadsUpPayout(botPair)), session.settleHand().getPots());
    }

    @Test
    void automaticBotMuckPublishesTheUncontestedResultWithTheClosingAction() {
        GameState river = headsUpRiver(Rank.QUEEN, PlayerType.BOT);
        SetupSession session = FundedTableFixture.at(river);
        ReviewedHand review = session.beginReview(false, false);
        actPassively(session);
        actPassively(session);
        assertEquals(List.of("p1"), session.getResult().orElseThrow().getWinnerIds());
        assertTrue(session.getResult().orElseThrow().isUncontested());
        List<Map<String, Object>> disclosures = review.events().stream()
                .filter(event -> Set.of("SHOWDOWN_REVEALED", "MUCKED").contains(event.get("kind")))
                .collect(Collectors.toList());
        assertEquals(2, disclosures.size());
        assertEquals("SHOWDOWN_REVEALED", disclosures.get(0).get("kind"));
        assertEquals("p1", disclosures.get(0).get("playerId"));
        assertEquals(Map.of("kind", "MUCKED", "playerId", "p0", "street", GamePhase.SHOWDOWN),
                disclosures.get(1));
        assertEquals(ReviewedHand.Visibility.MUCKED, review.visibility().get("p0"));
        assertEquals(Set.of("p1"), review.shown().keySet());
        assertEquals(List.of(Map.of("p1", 200L)), session.settleHand().getPots());
    }

    @Test
    void aFoldedStrongerHandDoesNotMakeABotMuckItsTie() {
        GameState river = headsUpRiver(Rank.KING, PlayerType.HUMAN);
        List<PlayerState> seats = new ArrayList<>(river.getPlayerStates());
        seats.set(2, seat(2, 1, 0, PlayerStatus.FOLDED,
                pair(Rank.ACE, Suit.CLUBS, Suit.DIAMONDS)));
        GameConfig funded = river.getConfig().withTableTotal(river.getTotalChips() + 1);
        GameState withFold = new GameState(
                new HandContext(funded, river.getHandId(), new HandPositions(0, 1, 2)),
                seats,
                new BoardState(river.getCommunityCards(), List.of()),
                new RoundState(GamePhase.RIVER, Optional.of("p1"), river.getBettingProgress()),
                new BettingHistory());
        SetupSession session = FundedTableFixture.at(withFold);
        ReviewedHand review = session.beginReview(false, false);
        actPassively(session);
        actPassively(session);
        session.showCards("p1");

        assertEquals(Set.of("p0", "p1"), review.shown().keySet());
        assertEquals(List.of(Map.of("p0", 100L, "p1", 100L)), session.settleHand().getPots());
    }

    @Test
    void optionalBotExposureShowsTheBotWinnerButKeepsTheHumanFoldPrivate() {
        GameState river = headsUpRiver(Rank.QUEEN, PlayerType.HUMAN);
        SetupSession session = FundedTableFixture.at(river);
        ReviewedHand review = session.beginReview(false, true);
        assertEquals("p1", foldCurrentPlayer(session));

        assertEquals(Set.of("p1"), review.folded());
        assertEquals(Set.of("p0"), review.shown().keySet());
        assertEquals(ReviewedHand.Visibility.VOLUNTARILY_SHOWN, review.visibility().get("p0"));
        assertEquals(ReviewedHand.Visibility.HIDDEN, review.visibility().get("p1"));
        assertEquals(List.of(Map.of("p0", 200L)), session.settleHand().getPots());
    }

    @Test
    void foldedBotStaysPrivateAndCannotMakeAHumanDisclosureRequest() {
        GameState river = headsUpRiver(Rank.ACE, PlayerType.HUMAN);
        SetupSession session = FundedTableFixture.at(river);
        ReviewedHand review = session.beginReview(false, false);
        actPassively(session);
        assertEquals("p0", foldCurrentPlayer(session));

        assertThrows(IllegalArgumentException.class, () -> session.showCards("p0"));
        assertTrue(review.disclosure("p0").isEmpty());
        assertTrue(review.disclosure("unseated").isEmpty());
        assertEquals(ReviewedHand.Visibility.HIDDEN, review.visibility().get("p0"));
        assertTrue(review.shown().isEmpty());
        assertEquals(List.of(Map.of("p1", 200L)), session.settleHand().getPots());
    }

    @Test
    void immediateBotFoldRecordsItsCardsBeforeTheShowdownEvent() {
        GameState river = headsUpRiver(Rank.ACE, PlayerType.HUMAN);
        SetupSession session = FundedTableFixture.at(river);
        ReviewedHand review = session.beginReview(true, true);
        actPassively(session);
        int beforeFold = review.events().size();
        assertEquals("p0", foldCurrentPlayer(session));

        List<Map<String, Object>> events = review.events();
        List<String> expectedKinds = List.of("FOLD", "VOLUNTARILY_SHOWN", "SHOWDOWN");
        List<Object> recordedKinds = events.subList(beforeFold, events.size()).stream()
                .map(event -> event.get("kind"))
                .collect(Collectors.toList());

        assertEquals(expectedKinds, recordedKinds);
        assertEquals(river.getPlayerStates().get(0).getHoleCards(), review.shown().get("p0"));
        assertEquals(List.of(Map.of("p1", 200L)), session.settleHand().getPots());
    }

    @Test
    void paidHandWithoutAcceptedActionsCannotStartReview() {
        GameState river = headsUpRiver(Rank.ACE, PlayerType.HUMAN);
        BettingEngine engine = new BettingEngine();
        GameState checked = engine.apply(river, new ActionRequest("p1", ActionType.CHECK))
                .getState();
        GameState closed = engine.apply(checked, new ActionRequest("p0", ActionType.CHECK))
                .getState();
        GameState showdown = engine.advanceStreet(closed);
        SetupSession session = FundedTableFixture.at(showdown);
        Settlement paid = session.settleHand();

        assertTrue(session.getAcceptedActions().isEmpty());
        assertThrows(IllegalStateException.class, () -> session.beginReview(false, false));
        assertSame(paid, session.getSettlement().orElseThrow());
    }

    @Test
    void uncontestedAllInWinsWithoutATabledHandOrRunout() {
        SetupSession session = fixedDeal();
        ReviewedHand review = session.beginReview(true, false, true);
        String winner = current(session);
        session.submitAction(new ActionRequest(winner, ActionType.RAISE, 1000));
        String folder = foldCurrentPlayer(session);
        assertEquals(Optional.of(ReviewedHand.Disclosure.OPTIONAL), review.disclosure(folder));
        session.showCards(folder);
        while (session.getResult().isEmpty()) {
            foldCurrentPlayer(session);
        }
        assertTrue(review.immediate());
        assertEquals(List.of(winner), session.getResult().orElseThrow().getWinnerIds());
        assertTrue(review.nextToShow().isEmpty());
        assertEquals(Set.of(folder), review.shown().keySet());
        assertTrue(review.runout().isEmpty());
        assertTrue(review.events().stream().noneMatch(event -> "DEAL".equals(event.get("kind"))));
        Settlement paid = session.settleHand();
        assertEquals(List.of(Map.of(winner, 50L)), paid.getPots());
        assertEquals(980L, paid.getRefunds().get(winner));
    }

    @Test
    void riverAllInTablesBothHandsWithoutRestartingTheBoardRunout() {
        GameState river = headsUpRiver(Rank.ACE, PlayerType.HUMAN);
        SetupSession session = FundedTableFixture.at(river);
        ReviewedHand review = session.beginReview(false, false);
        session.submitAction(new ActionRequest("p1", ActionType.BET, 2900));
        assertTrue(review.shown().isEmpty());
        assertEquals(Map.of("p0", "BTN/SB", "p1", "BB"), review.events().get(0).get("positions"));
        session.submitAction(new ActionRequest("p0", ActionType.CALL));
        assertTrue(review.runout().isEmpty());
        assertEquals(Set.of("p0", "p1"), review.shown().keySet());
        assertEquals(3, review.events().stream()
                .filter(event -> "DEAL".equals(event.get("kind"))).count());
        assertEquals(List.of(Map.of("p0", 6000L)), session.settleHand().getPots());
    }

    @Test
    void preflopWinnerCanShowWithoutPublishingAHandCategory() {
        SetupSession session = fixedDeal();
        ReviewedHand review = session.beginReview(false, false);
        while (session.getResult().isEmpty()) {
            foldCurrentPlayer(session);
        }
        String winner = session.getResult().orElseThrow().getWinnerIds().get(0);
        Settlement paid = session.settleHand();
        assertTrue(session.getView().orElseThrow().getCommunityCards().isEmpty());
        assertTrue(review.shown().isEmpty());

        session.showCards(winner);

        List<Card> cards = review.ownerCards(winner);
        assertEquals(Map.of(winner, cards), review.shown());
        assertTrue(review.categories().isEmpty());
        assertTrue(review.winningCards().isEmpty());
        assertEquals(Map.of("kind", "VOLUNTARILY_SHOWN", "street", GamePhase.SHOWDOWN,
                "playerId", winner, "cards", cards), lastEvent(review));
        assertSame(paid, session.getSettlement().orElseThrow());
    }

    @Test
    void winningCategoryCanBePublishedWithExactlyFiveKnownCards() {
        SetupSession session = fixedDeal();
        ReviewedHand review = session.beginReview(false, false);
        while (phase(session) == GamePhase.PREFLOP) {
            actPassively(session);
        }
        assertEquals(GamePhase.FLOP, phase(session));
        while (session.getResult().isEmpty()) {
            foldCurrentPlayer(session);
        }
        String winner = session.getResult().orElseThrow().getWinnerIds().get(0);
        session.settleHand();
        session.showCards(winner);
        List<Card> known = holding(session.getView().orElseThrow().getCommunityCards(),
                review.ownerCards(winner));
        assertEquals(PokerHandEvaluator.HAND_SIZE, known.size());
        String category = new PokerHandEvaluator().category(known);
        assertEquals(Map.of(winner, category), review.categories());
        assertEquals(category, lastEvent(review).get("category"));
    }

    private static Map<String, Long> expectedHeadsUpPayout(Rank botPair) {
        if (botPair == Rank.QUEEN) {
            return Map.of("p1", 200L);
        }
        return botPair == Rank.KING ? Map.of("p0", 100L, "p1", 100L) : Map.of("p0", 200L);
    }

    private static GameState headsUpRiver(Rank botPair, PlayerType opponentType) {
        List<PlayerState> seats = new ArrayList<>();
        seats.add(new PlayerState(new Player("p0", 0, PlayerType.BOT, 2900),
                PlayerStatus.ACTIVE, pair(botPair, Suit.HEARTS, Suit.SPADES), 0, 100));
        seats.add(new PlayerState(new Player("p1", 1, opponentType, 2900),
                PlayerStatus.ACTIVE, pair(Rank.KING, Suit.CLUBS, Suit.DIAMONDS), 0, 100));
        for (int index = 2; index < GameConfig.SEAT_COUNT; index++) {
            seats.add(seat(index, 0, 0, PlayerStatus.ELIMINATED, List.of()));
        }
        List<Card> board = List.of(new Card(Rank.TWO, Suit.HEARTS), new Card(Rank.FOUR, Suit.CLUBS),
                new Card(Rank.SIX, Suit.DIAMONDS), new Card(Rank.EIGHT, Suit.SPADES),
                new Card(Rank.JACK, Suit.HEARTS));
        Set<String> pending = Set.of("p0", "p1");
        return new GameState(
                new HandContext(new GameConfig(), "heads-up", new HandPositions(0, 0, 1)),
                seats,
                new BoardState(board, List.of()),
                new RoundState(GamePhase.RIVER, Optional.of("p1"),
                        new BettingProgress(0, 20, pending, pending)),
                new BettingHistory());
    }

    private static List<Card> pair(Rank rank, Suit left, Suit right) {
        return List.of(new Card(rank, left), new Card(rank, right));
    }

    private static SetupSession fixedDeal() {
        SetupSession session = FundedTableFixture.session(new GameConfig(),
                new Random(DEALER_SEED), new Random(DECK_SEED));
        FundedTableFixture.open(session, GameConfig.SEAT_COUNT);
        return session;
    }

    private static String foldCurrentPlayer(SetupSession session) {
        String folder = current(session);
        session.submitAction(new ActionRequest(folder, ActionType.FOLD));
        return folder;
    }

    private static void playToShowdown(SetupSession session, ReviewedHand review) {
        for (int turn = 0; turn < PASSIVE_ACTION_LIMIT && review.nextToShow().isEmpty(); turn++) {
            actPassively(session);
        }
        assertTrue(review.nextToShow().isPresent(), "The passive hand must reach showdown");
    }

    private static GamePhase phase(SetupSession session) {
        return session.getView().orElseThrow().getPhase();
    }

    private static void actPassively(SetupSession session) {
        ActionType action = session.getAvailableActions().contains(ActionType.CHECK)
                ? ActionType.CHECK : ActionType.CALL;
        session.submitAction(new ActionRequest(current(session), action));
    }

    private static Set<String> showFirstAndMuckOthers(SetupSession session, ReviewedHand review,
            String claimant) {
        session.showCards(claimant);
        for (int choice = 1; choice < GameConfig.SEAT_COUNT && review.nextToShow().isPresent();
                choice++) {
            session.muckCards(review.nextToShow().orElseThrow());
        }
        assertTrue(review.nextToShow().isEmpty());
        return review.withdrawnClaims();
    }

    private static List<Card> holding(List<Card> board, List<Card> holeCards) {
        List<Card> holding = new ArrayList<>(board);
        holding.addAll(holeCards);
        return holding;
    }

    private static Map<String, Object> deal(GamePhase street, List<Card> board) {
        return Map.of("kind", "DEAL", "street", street, "board", List.copyOf(board));
    }

    private static Map<String, Object> lastEvent(ReviewedHand review) {
        List<Map<String, Object>> events = review.events();
        return events.get(events.size() - 1);
    }

    private static PlayerState seat(int seat, long stack, long contribution,
            PlayerStatus status, List<Card> cards) {
        return new PlayerState(new Player("p" + seat, seat, PlayerType.HUMAN, stack),
                status, cards, contribution, contribution);
    }
}
