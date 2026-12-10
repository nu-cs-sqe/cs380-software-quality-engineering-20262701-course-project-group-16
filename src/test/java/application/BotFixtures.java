package application;

import bot.EquityPot;
import bot.EquityRequest;
import bot.MonteCarloEquityEstimator;
import bot.policy.BotPersonality;
import bot.UniformDealSampler;
import domain.model.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

public final class BotFixtures {
    private static final int HAND_ACTION_LIMIT = 200;
    private static final int TRIALS_PER_DECISION = 32;

    private BotFixtures() { }

    /** A fixed preflop decision without opening a session or running a betting engine. */
    static BotTurn turn(int trials) {
        List<Card> heroCards = List.of(new Card(Rank.ACE, Suit.HEARTS),
                new Card(Rank.KING, Suit.HEARTS));
        List<PlayerState> seats = new ArrayList<>();
        seats.add(new PlayerState(new Player("hero", 0, PlayerType.BOT, 2990),
                PlayerStatus.ACTIVE, heroCards, 10, 10));
        seats.add(new PlayerState(new Player("opponent", 1, PlayerType.HUMAN, 2980),
                PlayerStatus.ACTIVE, List.of(new Card(Rank.QUEEN, Suit.SPADES),
                        new Card(Rank.JACK, Suit.SPADES)), 20, 20));
        for (int seat = 2; seat < GameConfig.SEAT_COUNT; seat++) {
            seats.add(new PlayerState(new Player("out-" + seat, seat, PlayerType.BOT, 0),
                    PlayerStatus.ELIMINATED, List.of(), 0, 0));
        }
        Set<String> live = Set.of("hero", "opponent");
        HandContext hand = new HandContext(new GameConfig(), "hand", new HandPositions(0, 0, 1));
        RoundState round = new RoundState(GamePhase.PREFLOP, Optional.of("hero"),
                new BettingProgress(20, 20, live, live));
        GameState state = new GameState(hand, seats, new BoardState(List.of(), List.of()),
                round, new BettingHistory());
        EquityRequest scenario = new EquityRequest("hero", heroCards, List.of(),
                List.of("opponent"), List.of(new EquityPot("main", 40, live)), trials);
        LegalActions legal = PolicyLegalFixtures.wager(10, ActionType.RAISE, 20, 20, 3000);
        BotTurn.Decision decision = new BotTurn.Decision("match", 1, state.viewFor("hero"), legal);
        return new BotTurn(decision, new BotCallProjection(scenario, 0),
                Map.of(), BotPersonality.BALANCED);
    }

    static GameInitializer initializer() {
        Random dealer = new Random(1) {
            @Override public int nextInt(int bound) {
                return 0;
            }
        };
        return new GameInitializer(new GameConfig(), dealer, new Random(380));
    }

    public static SetupSession seededTableSession() {
        return new SetupSession(initializer());
    }

    static SetupSession started(int humans) {
        SetupSession session = seededTableSession();
        FundedTableFixture.open(session, humans);
        return session;
    }

    static String actor(SetupSession session) {
        SetupView view = session.getView().orElseThrow();
        return view.getPlayers().get(view.getCurrentActorSeat()).getId();
    }

    static ActionRequest passive(SetupSession session) {
        return new ActionRequest(actor(session),
                session.getAvailableActions().contains(ActionType.CHECK)
                        ? ActionType.CHECK : ActionType.CALL);
    }

    static List<AcceptedAction> playPassiveBots(SetupSession session) {
        List<AcceptedAction> decisions = new ArrayList<>();
        for (int index = 0; index < HAND_ACTION_LIMIT; index++) {
            if (session.getBotTurn(1).isEmpty()) {
                session.refreshPrivateHandoff();
                return List.copyOf(decisions);
            }
            decisions.add(session.submitAction(passive(session)));
        }
        throw new AssertionError("Passive bots did not finish within the action limit.");
    }

    static void playAdaptiveHandToResult(SetupSession session) {
        BotComputer computer = seededBotComputer();
        long openingChipTotal = chipTotal(session);
        for (int playedActions = 0;
                playedActions < HAND_ACTION_LIMIT && session.getResult().isEmpty();
                playedActions++) {
            session.getBotTurn(TRIALS_PER_DECISION).ifPresentOrElse(
                    turn -> {
                        ActionRequest decision = computer.decide(turn, () -> false);
                        assertTrue(session.applyBotDecision(turn, decision));
                    },
                    () -> session.submitAction(passive(session)));
            assertEquals(openingChipTotal, chipTotal(session));
        }
        assertTrue(session.getResult().isPresent(),
                "The hand must finish within " + HAND_ACTION_LIMIT + " actions");
    }

    private static BotComputer seededBotComputer() {
        Random deals = new Random(380);
        Random decisions = new Random(16);
        MonteCarloEquityEstimator equity = new MonteCarloEquityEstimator(new PokerHandEvaluator(),
                new UniformDealSampler(deals::nextInt));
        return new BotComputer(equity::estimate, decisions::nextDouble);
    }

    static long chipTotal(SetupSession session) {
        SetupView view = session.getView().orElseThrow();
        return view.getPot() + view.getPlayers().stream().mapToLong(Player::getChipStack).sum();
    }

    static void finish(SetupSession session) {
        int decisions = 0;
        while (session.getResult().isEmpty() && decisions++ < 100) {
            session.submitAction(passive(session));
        }
        if (session.getResult().isEmpty()) throw new AssertionError("Hand did not finish.");
    }
}
