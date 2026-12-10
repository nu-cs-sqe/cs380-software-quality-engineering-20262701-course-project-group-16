package application;

import bot.BotEstimateValues;
import domain.model.ActionRequest;
import domain.model.ActionType;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BotComputerTest {
    @Tag("integration")
    @Test
    void bc01UsesOnlyCapturedInputsAndSuppliedRandomness() {
        SetupSession session = BotFixtures.started(1);
        BotTurn turn = session.getBotTurn(64).orElseThrow();
        AtomicInteger estimates = new AtomicInteger();
        BotComputer computer = new BotComputer((request, cancelled) -> {
            assertSame(turn.getScenario(), request);
            assertFalse(cancelled.getAsBoolean());
            estimates.incrementAndGet();
            return BotEstimateValues.fixed(request, 0.9);
        }, () -> Math.nextDown(1.0));
        ActionRequest action = computer.decide(turn, () -> false);
        assertEquals(turn.getView().getViewerId(), action.getPlayerId());
        assertEquals(ActionType.RAISE, action.getType());
        assertTrue(turn.getLegalActions().getWager().orElseThrow()
                .allows(action.getTargetAmount().orElseThrow()));
        assertEquals(1, estimates.get());
        assertEquals(30, session.getView().orElseThrow().getPot());
        assertTrue(session.getAcceptedActions().isEmpty());
    }

    @Tag("unit")
    @Test
    void bc02CancellationBeforeCalculationSkipsEstimationAndSampling() {
        BotComputer computer = new BotComputer((request, stop) -> fail("Unneeded estimate"),
                () -> fail("Unneeded random draw"));
        BotTurn turn = BotFixtures.turn(64);
        assertThrows(CancellationException.class, () -> computer.decide(turn, () -> true));
    }

    @Tag("integration")
    @Test
    void bc02CancellationAfterSimulationSkipsSampling() {
        BotTurn turn = BotFixtures.turn(64);
        AtomicBoolean cancelled = new AtomicBoolean(false);
        AtomicInteger estimates = new AtomicInteger();
        AtomicInteger draws = new AtomicInteger();
        BotComputer computer = new BotComputer((request, stop) -> {
            estimates.incrementAndGet();
            cancelled.set(true);
            return BotEstimateValues.fixed(request, 0.9);
        }, () -> {
            draws.incrementAndGet();
            return 0.5;
        });
        assertThrows(CancellationException.class, () -> computer.decide(turn, cancelled::get));
        assertEquals(1, estimates.get());
        assertEquals(0, draws.get());
    }

    @Tag("integration")
    @Test
    void bc03EstimatorFailureReachesTheCaller() {
        BotTurn turn = BotFixtures.turn(1);
        IllegalStateException failure = new IllegalStateException("estimator failed");
        BotComputer broken = new BotComputer((request, stop) -> {
            throw failure;
        }, () -> fail("A failed estimate must not sample the policy"));
        assertSame(failure, assertThrows(IllegalStateException.class,
                () -> broken.decide(turn, () -> false)));
    }

    @Tag("integration")
    @Test
    void bc03InvalidQuantileIsRejectedByTheSampledPolicy() {
        BotTurn turn = BotFixtures.turn(1);
        BotComputer badDraw = new BotComputer((request, stop) ->
                BotEstimateValues.fixed(request, 0.9), () -> 1);
        assertThrows(IllegalArgumentException.class, () -> badDraw.decide(turn, () -> false));
    }
}
