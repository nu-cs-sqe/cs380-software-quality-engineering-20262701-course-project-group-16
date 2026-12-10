package application;

import bot.MonteCarloEquityEstimator;
import bot.UniformDealSampler;
import domain.model.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import static org.junit.jupiter.api.Assertions.*;

public final class BotFixtures {
    private static final int HAND_ACTION_LIMIT = 200;
    private static final int TRIALS_PER_DECISION = 32;

    private BotFixtures() { }

    static GameInitializer initializer() {
        Random dealer = new Random(1) {
            @Override public int nextInt(int bound) {
                return 0;
            }
        };
        return new GameInitializer(new GameConfig(), dealer, new Random(380));
    }

    public static SetupSession seededTableSession() {
        Random nextDeal = new Random(380);
        return new SetupSession(initializer(), new BettingEngine(), new ShowdownResolver(),
                HandStatistics::start, new NextHand(nextDeal));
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
