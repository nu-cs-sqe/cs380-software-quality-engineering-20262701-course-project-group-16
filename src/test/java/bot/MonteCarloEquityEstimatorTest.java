package bot;

import domain.model.*;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static org.junit.jupiter.api.Assertions.*;

@Tag("unit")
class MonteCarloEquityEstimatorTest {
    private static final HandEvaluator ORDER = (first, second) ->
            Integer.compare(first.get(0).getRank().ordinal(), second.get(0).getRank().ordinal());

    @ParameterizedTest
    @EnumSource(value = Rank.class, names = {"NINE", "TEN", "JACK"})
    void mcC01AccountsForWinsLossesAndTwoWayTies(Rank opponent) {
        EquityEstimator estimator = new MonteCarloEquityEstimator(ORDER,
                r -> EquityFixtures.deal(opponent));
        EquityEstimate estimate = estimator.estimate(EquityFixtures.request(2, 1));
        double expected = opponent == Rank.NINE ? 1 : opponent == Rank.TEN ? 0.5 : 0;
        assertEquals(expected, estimate.getEquity());
        assertEquals(expected, estimate.getPotShares().get("main"));
        assertEquals(120 * expected, estimate.getExpectedPayout());
        assertEquals(2, estimate.getSimulations());
        assertThrows(UnsupportedOperationException.class, () -> estimate.getPotShares().clear());
    }
    @Test
    void mcC02DividesMultiwayTiesAndDoesNotCountATieBeforeALaterStrongerHand() {
        MonteCarloEquityEstimator tied = new MonteCarloEquityEstimator(ORDER,
                r -> EquityFixtures.deal(Rank.TEN, Rank.TEN));
        assertEquals(1.0 / 3, tied.estimate(EquityFixtures.request(3, 2)).getEquity(), 1e-12);
        MonteCarloEquityEstimator later = new MonteCarloEquityEstimator(ORDER,
                r -> EquityFixtures.deal(Rank.TEN, Rank.JACK));
        assertEquals(0, later.estimate(EquityFixtures.request(1, 2)).getEquity());
    }
    @Test
    void mcC03SeparatesSidePotEligibilityAndCachesComparisonsAcrossPots() {
        AtomicInteger comparisonCount = new AtomicInteger();
        MonteCarloEquityEstimator estimator = new MonteCarloEquityEstimator((hero, opponent) -> {
            comparisonCount.incrementAndGet();
            return ORDER.compare(hero, opponent);
        }, sample -> EquityFixtures.deal(Rank.NINE, Rank.TEN));
        List<String> opponents = List.of("p1", "p2");
        EquityPot main = new EquityPot("main", 100, Set.of("hero", "p1", "p2"));
        EquityPot side = new EquityPot("side", 200, Set.of("hero", "p1"));
        EquityPot ineligible = new EquityPot("ineligible", 300, Set.of("p1"));
        EquityRequest request = new EquityRequest("hero", EquityFixtures.HOLE, EquityFixtures.BOARD,
                opponents, List.of(main, side, ineligible), 2);

        EquityEstimate estimate = estimator.estimate(request);

        assertEquals(Map.of("main", 0.5, "side", 1.0, "ineligible", 0.0), estimate.getPotShares());
        assertEquals(250, estimate.getExpectedPayout());
        assertEquals(250.0 / 300, estimate.getEquity(), 1e-12);
        assertEquals(4, comparisonCount.get(), "Each opponent is compared once per trial");
    }
    @Test
    void mcC04AveragesTrialSharesRatherThanCountingOnlyOutrightWins() {
        AtomicInteger sample = new AtomicInteger();
        Rank[] opponents = {Rank.NINE, Rank.TEN, Rank.JACK};
        MonteCarloEquityEstimator estimator = new MonteCarloEquityEstimator(ORDER,
                r -> EquityFixtures.deal(opponents[sample.getAndIncrement()]));
        EquityEstimate estimate = estimator.estimate(EquityFixtures.request(3, 1));
        assertEquals(0.5, estimate.getEquity());
        assertEquals(60, estimate.getExpectedPayout());
        assertEquals(3, sample.get());
    }
    @Test
    void mcC05SingleEligiblePlayerReceivesThePotWithoutComparison() {
        MonteCarloEquityEstimator estimator = new MonteCarloEquityEstimator((a, b) -> {
            throw new AssertionError("No opponents to compare");
        }, r -> EquityFixtures.deal());
        EquityEstimate estimate = estimator.estimate(EquityFixtures.request(1, 0));
        assertEquals(1, estimate.getEquity());
        assertEquals(120, estimate.getExpectedPayout());
    }
    @Test
    void mcC07CancellationDoesNotReturnPartialResultsOrRetainAggregates() {
        AtomicInteger samples = new AtomicInteger();
        MonteCarloEquityEstimator estimator = new MonteCarloEquityEstimator(ORDER, r -> {
            samples.incrementAndGet();
            return EquityFixtures.deal(Rank.NINE);
        });
        EquityRequest request = EquityFixtures.request(3, 1);
        assertThrows(CancellationException.class, () -> estimator.estimate(request, () -> true));
        assertEquals(0, samples.get());
        assertThrows(CancellationException.class,
                () -> estimator.estimate(request, () -> samples.get() >= 1));
        assertEquals(1, samples.get());
        assertEquals(1, estimator.estimate(request).getEquity());
        assertEquals(4, samples.get());
    }
    @Test
    void mcC08HonorsThreadInterruptionWithoutClearingIt() {
        MonteCarloEquityEstimator estimator = new MonteCarloEquityEstimator(ORDER, r -> {
            throw new AssertionError("An interrupted calculation cannot sample");
        });
        try {
            Thread.currentThread().interrupt();
            assertThrows(CancellationException.class,
                    () -> estimator.estimate(EquityFixtures.request(1, 0)));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }
    @Test
    void mcC09PropagatesCollaboratorFailuresWithoutPublishingAResult() {
        IllegalArgumentException failure = new IllegalArgumentException("evaluator unavailable");
        MonteCarloEquityEstimator evaluation = new MonteCarloEquityEstimator((a, b) -> {
            throw failure;
        },
                r -> EquityFixtures.deal(Rank.NINE));
        assertSame(failure, assertThrows(IllegalArgumentException.class,
                () -> evaluation.estimate(EquityFixtures.request(1, 1))));
        MonteCarloEquityEstimator sampling = new MonteCarloEquityEstimator(ORDER, r -> {
            throw failure;
        });
        assertSame(failure, assertThrows(IllegalArgumentException.class,
                () -> sampling.estimate(EquityFixtures.request(1, 0))));
    }
    @Test
    void mcC10StrongerHeroStillCannotWinAnIneligibleSidePot() {
        EquityRequest request = new EquityRequest("hero", EquityFixtures.HOLE, EquityFixtures.BOARD,
                List.of("p1"), List.of(new EquityPot("main", 100, Set.of("hero", "p1")),
                        new EquityPot("other", 200, Set.of("p1"))), 1);
        EquityEstimate estimate = new MonteCarloEquityEstimator(ORDER,
                ignored -> EquityFixtures.deal(Rank.NINE)).estimate(request);
        assertEquals(Map.of("main", 1.0, "other", 0.0), estimate.getPotShares());
        assertEquals(1, estimate.getEquity());
        assertEquals(100, estimate.getExpectedPayout());
    }

}
