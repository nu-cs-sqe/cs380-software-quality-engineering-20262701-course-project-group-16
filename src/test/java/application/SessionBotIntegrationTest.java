package application;

import static application.FundedTableFixture.dealtHand;

import static application.BotFixtures.playPassiveBots;
import bot.EquityRequest;
import bot.learning.OpponentBeliefs;
import bot.policy.BotPersonality;
import domain.model.*;
import java.util.*;
import java.util.function.Consumer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

@Tag("integration")
class SessionBotIntegrationTest {
    @Test
    void sb01CapturesOnlyFilteredImmutableBotDataAndBoundedWork() {
        SetupSession empty = new SetupSession();
        assertTrue(empty.getBotTurn(64).isEmpty());
        for (int count : new int[] {0, -1, EquityRequest.MAX_SIMULATIONS + 1}) {
            assertThrows(IllegalArgumentException.class, () -> empty.getBotTurn(count));
        }
        SetupSession session = BotFixtures.started(1);
        session.revealCards();
        BotTurn turn = session.getBotTurn(64).orElseThrow();
        String actor = BotFixtures.actor(session);
        assertEquals(actor, turn.getView().getViewerId());
        assertEquals(0, turn.getRevision());
        assertFalse(turn.getMatchId().isBlank());
        assertEquals(2, turn.getView().getPlayers().get(3).getHoleCards().size());
        assertTrue(turn.getView().getPlayers().get(0).getHoleCards().isEmpty());
        assertEquals(2, session.getView().orElseThrow().getHoleCards().size());
        assertEquals(64, turn.getScenario().getSimulations());
        assertEquals(5, turn.getScenario().getOpponents().size());
        assertEquals(50, turn.getScenario().getEligiblePotAmount());
        assertEquals(2, turn.getScenario().getPots().size());
        assertEquals(0, turn.getCallRefund());
        assertEquals(20, turn.getLegalActions().getCallCost());
        assertEquals(BotPersonality.CAUTIOUS, turn.getPersonality());
        assertEquals(5, turn.getBeliefs().size());
        assertThrows(UnsupportedOperationException.class, () -> turn.getBeliefs().clear());
        assertEquals(1, session.getBotTurn(1).orElseThrow().getScenario().getSimulations());
        assertEquals(10000, session.getBotTurn(10000).orElseThrow().getScenario().getSimulations());
        assertTrue(session.getAcceptedActions().isEmpty());
    }

    @Test
    void sb02AppliesOnceAndPublishesLearningOnlyAfterAcceptance() {
        SetupSession session = BotFixtures.started(1);
        BotTurn first = session.getBotTurn(64).orElseThrow();
        String actor = first.getView().getViewerId();
        String observer = session.getView().orElseThrow().getPlayers().get(4).getId();
        Map<String, OpponentBeliefs> before = session.getBotBeliefs(observer);
        assertThrows(IllegalArgumentException.class, () -> session.applyBotDecision(first,
                new ActionRequest(actor, ActionType.CHECK)));
        assertThrows(IllegalArgumentException.class, () -> session.applyBotDecision(first,
                new ActionRequest(observer, ActionType.CALL)));
        assertEquals(0, session.getBotBeliefs(observer).get(actor).getObservedDecisions());
        assertTrue(session.applyBotDecision(first, new ActionRequest(actor, ActionType.CALL)));
        assertEquals(1, session.getBotBeliefs(observer).get(actor).getObservedDecisions());
        assertEquals(0, before.get(actor).getObservedDecisions());
        assertEquals(1, session.getAcceptedActions().size());
        long pot = session.getView().orElseThrow().getPot();
        assertFalse(session.applyBotDecision(first, new ActionRequest(actor, ActionType.CALL)));
        assertEquals(pot, session.getView().orElseThrow().getPot());
        assertEquals(1, session.getAcceptedActions().size());
        assertEquals(1, session.getBotBeliefs(observer).get(actor).getObservedDecisions());
        assertThrows(UnsupportedOperationException.class,
                () -> session.getBotBeliefs(observer).clear());
        assertThrows(IllegalArgumentException.class, () -> session.getBotBeliefs("unknown"));
    }

    @Test
    void sb03CancellationInvalidatesWithoutChangingTheHandOrHumanPrivacy() {
        SetupSession session = BotFixtures.started(1);
        session.revealCards();
        BotTurn old = session.getBotTurn(64).orElseThrow();
        SetupView before = session.getView().orElseThrow();
        session.invalidateBotTurns();
        BotTurn current = session.getBotTurn(64).orElseThrow();
        assertTrue(current.getRevision() > old.getRevision());
        assertFalse(session.applyBotDecision(old, BotFixtures.passive(session)));
        assertEquals(before.getPot(), session.getView().orElseThrow().getPot());
        assertEquals(before.getHoleCards(), session.getView().orElseThrow().getHoleCards());
        assertTrue(session.getAcceptedActions().isEmpty());
        assertTrue(session.applyBotDecision(current, BotFixtures.passive(session)));
        assertTrue(session.getView().orElseThrow().getHoleCards().isEmpty());
    }

    @Test
    void sb04RestartIdentityRejectsOldResultsEvenWithIdenticalPlayersAndHandId() {
        GameState fixed = dealtHand(BotFixtures.initializer(), Set.of(0));
        SetupSession session = FundedTableFixture.withOpening(fixed);
        FundedTableFixture.openFixedHand(session, fixed);
        BotTurn first = session.getBotTurn(64).orElseThrow();
        FundedTableFixture.openFixedHand(session, fixed);
        BotTurn second = session.getBotTurn(64).orElseThrow();
        assertEquals(first.getView().getHandId(), second.getView().getHandId());
        assertEquals(first.getRevision(), second.getRevision());
        assertNotEquals(first.getMatchId(), second.getMatchId());
        assertFalse(session.applyBotDecision(first, BotFixtures.passive(session)));
        assertTrue(session.applyBotDecision(second, BotFixtures.passive(session)));
    }

    @Test
    void sb05HumanAndFinishedTurnsNeedNoJobAndNextHandRetainsLearning() {
        SetupSession humans = BotFixtures.started(6);
        assertTrue(humans.getBotTurn(64).isEmpty());
        SetupSession session = BotFixtures.started(1);
        BotTurn old = session.getBotTurn(64).orElseThrow();
        String observer = old.getView().getViewerId();
        String human = session.getView().orElseThrow().getPlayers().get(0).getId();
        BotFixtures.finish(session);
        assertFalse(session.isCurrentBotTurn(old));
        assertTrue(session.getBotTurn(64).isEmpty());
        long learned = session.getBotBeliefs(observer).get(human).getObservedDecisions();
        assertTrue(learned > 0);
        session.settleHand();
        assertTrue(session.getBotTurn(64).isEmpty());
        session.nextHand();
        BotTurn next = session.getBotTurn(64).orElseThrow();
        assertEquals(old.getMatchId(), next.getMatchId());
        assertNotEquals(old.getView().getHandId(), next.getView().getHandId());
        assertEquals(learned, session.getBotBeliefs(observer).get(human).getObservedDecisions());
        assertFalse(session.applyBotDecision(old, BotFixtures.passive(session)));
    }

    @Test
    void sb06DepartureFoldsNeverTeachPreferencesAndInvalidatePendingWork() {
        SetupSession session = BotFixtures.started(4);
        String quitter = BotFixtures.actor(session);
        String observer = session.getView().orElseThrow().getPlayers().get(4).getId();
        session.quit(quitter);
        assertEquals(1, session.getAcceptedActions().size());
        assertEquals(0, session.getBotBeliefs(observer).get(quitter).getObservedDecisions());
        SetupSession queued = BotFixtures.started(1);
        BotTurn old = queued.getBotTurn(64).orElseThrow();
        String human = queued.getView().orElseThrow().getPlayers().get(0).getId();
        queued.quit(human);
        assertEquals(1, queued.getAcceptedActions().size());
        assertEquals(human, queued.getAcceptedActions().get(0).getPlayerId());
        assertEquals(PlayerStatus.FOLDED, queued.getView().orElseThrow().getStatuses().get(0));
        assertFalse(queued.applyBotDecision(old, BotFixtures.passive(queued)));
        for (int index = 0; index < 3; index++) queued.submitAction(BotFixtures.passive(queued));
        queued.refreshPrivateHandoff();
        queued.refreshPrivateHandoff();
        String bot = queued.getView().orElseThrow().getPlayers().get(1).getId();
        assertEquals(0, queued.getBotBeliefs(bot).get(human).getObservedDecisions());
        new SetupSession().refreshPrivateHandoff();
    }

    @Test
    void sb07OldResultsAreIgnoredBeforeStartAndFromAnotherMatch() {
        SetupSession first = BotFixtures.started(1);
        BotTurn ticket = first.getBotTurn(64).orElseThrow();
        ActionRequest action = BotFixtures.passive(first);
        assertFalse(new SetupSession().applyBotDecision(ticket, action));
        assertFalse(BotFixtures.started(1).applyBotDecision(ticket, action));
        assertThrows(IllegalStateException.class, () -> new SetupSession().getBotBeliefs("bot"));
    }
    @Test
    void sb08ShortBlindPreviewSeparatesOldRefundFromNewCallingCost() {
        GameState base = dealtHand(BotFixtures.initializer(), Set.of(0));
        List<PlayerState> players = new ArrayList<>();
        for (PlayerState old : base.getPlayerStates()) {
            int seat = old.getPlayer().getSeat();
            long chips = seat == 3 ? 5985 : 0;
            Player player = new Player(old.getPlayer().getId(), seat,
                    old.getPlayer().getType(), chips);
            PlayerStatus status = seat == 0 ? PlayerStatus.ALL_IN
                    : seat == 3 ? PlayerStatus.ACTIVE : PlayerStatus.ELIMINATED;
            long contribution = seat == 0 ? 5 : seat == 3 ? 10 : 0;
            players.add(new PlayerState(player, status,
                    seat == 0 || seat == 3 ? old.getHoleCards() : List.of(),
                    contribution, contribution));
        }
        String actor = players.get(3).getPlayer().getId();
        GameState shortBlind = new GameState(
                new HandContext(new GameConfig(), "short-blind", new HandPositions(3, 3, 0)),
                players,
                new BoardState(List.of(), base.getRemainingDeck()),
                new RoundState(GamePhase.PREFLOP, Optional.of(actor),
                        new BettingProgress(20, 20, Set.of(actor), Set.of())),
                new BettingHistory());
        SetupSession session = FundedTableFixture.at(shortBlind);
        BotTurn turn = session.getBotTurn(32).orElseThrow();
        assertEquals(10, turn.getLegalActions().getCallCost());
        assertEquals(10, turn.getCallRefund());
        assertEquals(10, turn.getScenario().getEligiblePotAmount());
        assertEquals(1, turn.getScenario().getOpponents().size());
        BotComputer computer = new BotComputer((request, stop) ->
                bot.BotEstimateValues.fixed(request, 0), () -> 0.5);
        ActionRequest action = computer.decide(turn, () -> false);
        assertEquals(ActionType.CALL, action.getType());
        assertTrue(session.applyBotDecision(turn, action));
        assertTrue(session.getResult().isPresent());
        session.settleHand();
        assertEquals(15, session.getSettlement().orElseThrow().getRefunds().get(actor));
        assertEquals(6000, session.getView().orElseThrow().getPlayers().stream()
                .mapToLong(Player::getChipStack).sum());
    }

    @Test
    void sb09RejectsHandAndActorMismatchEvenAtTheSameRevision() {
        GameState opening = dealtHand(BotFixtures.initializer(), Set.of(0));
        SetupSession session = FundedTableFixture.at(opening);
        BotTurn current = session.getBotTurn(1).orElseThrow();
        String actor = current.getView().getViewerId();
        GameState nextHand = new GameState(
                new HandContext(opening.getConfig(), opening.getHandId() + "-next",
                        opening.getPositions()),
                opening.getPlayerStates(),
                new BoardState(opening.getCommunityCards(), opening.getRemainingDeck()),
                new RoundState(opening.getPhase(), opening.getCurrentActorId(),
                        opening.getBettingProgress()),
                opening.getBettingHistory());
        assertFalse(session.isCurrentBotTurn(copyTurn(current, nextHand.viewFor(actor))));
        String otherPlayer = opening.getPlayers().get(4).getId();
        assertNotEquals(actor, otherPlayer);
        assertFalse(session.isCurrentBotTurn(copyTurn(current, opening.viewFor(otherPlayer))));
        assertTrue(session.isCurrentBotTurn(current));
        assertTrue(session.getAcceptedActions().isEmpty());
    }

    @Test
    void sb10ClosedOpeningRoundAdvancesWithoutInventingAnAction() {
        GameState closed = dealtHand(BotFixtures.initializer(), Set.of(0));
        BettingEngine engine = new BettingEngine();
        for (int seat = 0; seat < 6; seat++) {
            String actor = closed.getCurrentActorId().orElseThrow();
            ActionType action = seat == 5 ? ActionType.CHECK : ActionType.CALL;
            closed = engine.apply(closed, new ActionRequest(actor, action)).getState();
        }
        assertTrue(closed.getCurrentActorId().isEmpty());

        SetupSession session = FundedTableFixture.at(closed);

        SetupView flop = session.getView().orElseThrow();
        assertEquals(GamePhase.FLOP, flop.getPhase());
        assertEquals(1, flop.getCurrentActorSeat());
        assertTrue(session.getAcceptedActions().isEmpty());
    }

    @Test
    void sb11LearningUsesPreActionLegalChoicesAndStreetResponsePosition() {
        SetupSession session = BotFixtures.started(1);
        String observer = session.getView().orElseThrow().getPlayers().get(5).getId();
        while (session.getResult().isEmpty()) {
            SetupView before = session.getView().orElseThrow();
            String actor = BotFixtures.actor(session);
            BettingStreet street = BettingStreet.valueOf(before.getPhase().name());
            Set<ResolvedActionType> choices = new HashSet<>();
            session.getAvailableActions().forEach(type ->
                    choices.add(ResolvedActionType.valueOf(type.name())));
            boolean position = before.getCurrentActorSeat()
                    == (street == BettingStreet.PREFLOP ? 2 : 0);
            bot.learning.DecisionContext context = new bot.learning.DecisionContext(
                    street, choices, position);
            long observations = actor.equals(observer) ? 0
                    : session.getBotBeliefs(observer).get(actor)
                    .getPrediction(context).getObservations();
            if (street != BettingStreet.PREFLOP && before.getCurrentActorSeat() == 1) {
                BotTurn free = session.getBotTurn(1).orElseThrow();
                assertEquals(0, free.getLegalActions().getCallCost());
                assertEquals(before.getPot(), free.getScenario().getEligiblePotAmount());
                assertEquals(0, free.getCallRefund());
            }
            session.submitAction(BotFixtures.passive(session));
            if (!actor.equals(observer)) {
                assertEquals(observations + 1, session.getBotBeliefs(observer).get(actor)
                        .getPrediction(context).getObservations());
            }
        }
        assertTrue(session.getBotTurn(1).isEmpty());
        session.refreshPrivateHandoff();
    }

    @Test
    void sb12PassiveBotDecisionsAlsoExcludeDeparturePreferences() {
        SetupSession session = BotFixtures.started(1);
        String human = session.getView().orElseThrow().getPlayers().get(0).getId();
        String observer = session.getView().orElseThrow().getPlayers().get(3).getId();
        session.quit(human);
        playPassiveBots(session);
        assertTrue(session.getResult().isPresent());
        assertEquals(0, session.getBotBeliefs(observer).get(human).getObservedDecisions());
    }

    @Test
    void sb13DeparturePumpSelectsTheActingHumanWithoutRevealingCards() {
        SetupSession session = BotFixtures.started(6);
        String previousViewer = session.getView().orElseThrow().getPlayers().get(0).getId();
        session.selectViewer(previousViewer);
        assertEquals(0, session.getView().orElseThrow().getViewerSeat());
        session.revealCards();
        session.refreshPrivateHandoff();
        assertEquals(3, session.getView().orElseThrow().getViewerSeat());
        assertTrue(session.getView().orElseThrow().getHoleCards().isEmpty());
    }

    @Test
    void sb14RecorderFailureDoesNotPublishLearningOrConsumeTheTurn() {
        java.util.concurrent.atomic.AtomicBoolean reject =
                new java.util.concurrent.atomic.AtomicBoolean(true);
        Consumer<AcceptedAction> validateRecording = action -> {
            if (reject.get()) {
                throw new IllegalStateException("Recorder rejected action");
            }
        };
        SetupSession session = new SetupSession(BotFixtures.initializer(), new BettingEngine(),
                new ShowdownResolver(), state -> new HandStatistics(state, validateRecording));
        FundedTableFixture.open(session, 1);
        BotTurn turn = session.getBotTurn(1).orElseThrow();
        String actor = turn.getView().getViewerId();
        String observer = turn.getView().getPlayers().get(4).getId();
        ActionRequest call = new ActionRequest(actor, ActionType.CALL);
        assertThrows(IllegalStateException.class, () -> session.applyBotDecision(turn, call));
        assertTrue(session.isCurrentBotTurn(turn));
        assertEquals(30, session.getView().orElseThrow().getPot());
        assertTrue(session.getAcceptedActions().isEmpty());
        assertEquals(0, session.getBotBeliefs(observer).get(actor).getObservedDecisions());
        reject.set(false);
        assertTrue(session.applyBotDecision(turn, call));
        assertEquals(1, session.getBotBeliefs(observer).get(actor).getObservedDecisions());
        assertFalse(session.applyBotDecision(turn, call));
    }

    private static BotTurn copyTurn(BotTurn turn, GameView view) {
        BotTurn.Decision decision = new BotTurn.Decision(turn.getMatchId(), turn.getRevision(),
                view, turn.getLegalActions());
        return new BotTurn(decision, turn.call(), turn.getBeliefs(), turn.getPersonality());
    }

}
