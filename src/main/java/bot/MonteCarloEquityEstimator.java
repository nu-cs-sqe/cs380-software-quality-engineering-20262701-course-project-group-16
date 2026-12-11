package bot;

import domain.model.Card;
import domain.model.HandEvaluator;
import domain.model.PokerHandEvaluator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.stream.IntStream;

/** Bounded equity simulation; worker-confined sources; no live state or totals are retained. */
public final class MonteCarloEquityEstimator implements EquityEstimator {
    private final HandEvaluator evaluator;
    private final DealSampler sampler;

    public MonteCarloEquityEstimator() {
        this(new PokerHandEvaluator(), new UniformDealSampler());
    }

    public MonteCarloEquityEstimator(HandEvaluator evaluator, DealSampler sampler) {
        this.evaluator = evaluator;
        this.sampler = sampler;
    }

    @Override
    public EquityEstimate estimate(EquityRequest request) {
        return estimate(request, () -> false);
    }

    /** Cancellation is checked between trials; no partial result is returned. */
    public EquityEstimate estimate(EquityRequest request, BooleanSupplier cancelled) {
        Map<String, Double> totals = new LinkedHashMap<>();
        request.getPots().forEach(pot -> totals.put(pot.getId(), 0.0));
        IntStream.range(0, request.getSimulations()).forEach(trial ->
                sampleTrial(request, cancelled, totals));
        return summarize(request, totals);
    }

    private void sampleTrial(EquityRequest request, BooleanSupplier cancelled,
            Map<String, Double> totals) {
        if (cancelled.getAsBoolean() || Thread.currentThread().isInterrupted()) {
            throw new CancellationException("Equity calculation was cancelled.");
        }
        Map<String, List<Card>> deal = sampler.sample(request);
        Map<String, Integer> comparisons = compareOpponents(request, deal);
        for (EquityPot pot : request.getPots()) {
            double trialShare = heroPotShare(request.getHeroId(), request.getOpponents(),
                    pot, comparisons);
            String potId = pot.getId();
            double cumulativeShare = totals.get(potId) + trialShare;
            totals.put(potId, cumulativeShare);
        }
    }

    private Map<String, Integer> compareOpponents(EquityRequest request,
            Map<String, List<Card>> deal) {
        Map<String, Integer> comparisons = new LinkedHashMap<>();
        List<Card> own = deal.get(request.getHeroId());
        for (String opponent : request.getOpponents()) {
            List<Card> opponentHolding = deal.get(opponent);
            int comparison = evaluator.compare(own, opponentHolding);

            comparisons.put(opponent, comparison);
        }
        return comparisons;
    }

    private double heroPotShare(String hero, List<String> opponents, EquityPot pot,
            Map<String, Integer> comparisons) {
        if (!pot.getEligiblePlayers().contains(hero)) {
            return 0;
        }
        int tied = 1;
        for (String opponent : opponents) {
            if (!pot.getEligiblePlayers().contains(opponent)) {
                continue;
            }
            int comparison = comparisons.get(opponent);
            if (comparison < 0) {
                return 0;
            }
            if (comparison == 0) {
                tied++;
            }
        }
        return 1.0 / tied;
    }

    private EquityEstimate summarize(EquityRequest request, Map<String, Double> totals) {
        int trials = request.getSimulations();
        Map<String, Double> shares = averagePotShares(totals, trials);
        double payout = request.getPots().stream().mapToDouble(pot -> {
            long potChips = pot.getAmount();
            double share = shares.get(pot.getId());
            return potChips * share;
        }).sum();
        // Bound floating-point accumulation at the mathematical maximum; do not round rates.
        double boundedPayout = Math.min(payout, request.getEligiblePotAmount());
        double equity = boundedPayout / request.getEligiblePotAmount();
        return new EquityEstimate(trials, shares, equity, boundedPayout);
    }

    private Map<String, Double> averagePotShares(Map<String, Double> totals, int trials) {
        Map<String, Double> shares = new LinkedHashMap<>();
        totals.forEach((potId, totalShare) -> {
            double averageShare = totalShare / trials;
            shares.put(potId, averageShare);
        });
        return shares;
    }
}
