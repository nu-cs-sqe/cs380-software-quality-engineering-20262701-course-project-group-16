package bot.learning;

import domain.model.ResolvedActionType;
import java.util.EnumMap;
import java.util.Map;

/** Immutable add-one categorical prediction over the supplied legal choices. */
public final class ActionPrediction {
    private final DecisionContext context;
    private final Map<ResolvedActionType, Long> counts;
    private final long observations;

    ActionPrediction(DecisionContext context) {
        this(context, emptyCounts(context), 0);
    }

    private ActionPrediction(DecisionContext context, Map<ResolvedActionType, Long> counts,
            long observations) {
        this.context = context;
        this.counts = Map.copyOf(counts);
        this.observations = observations;
    }

    private static Map<ResolvedActionType, Long> emptyCounts(DecisionContext context) {
        Map<ResolvedActionType, Long> empty = new EnumMap<>(ResolvedActionType.class);
        context.getLegalActions().forEach(action -> empty.put(action, 0L));
        return empty;
    }

    ActionPrediction withAction(ResolvedActionType action) {
        if (!counts.containsKey(action)) {
            throw new IllegalArgumentException("Only a supplied legal choice can be learned.");
        }
        Map<ResolvedActionType, Long> next = new EnumMap<>(counts);
        long actionCount = Math.incrementExact(counts.get(action));
        next.put(action, actionCount);
        long totalObservations = Math.incrementExact(observations);
        return new ActionPrediction(context, next, totalObservations);
    }

    public DecisionContext getContext() { return context; }
    public Map<ResolvedActionType, Long> getCounts() { return counts; }
    public long getObservations() { return observations; }

    public Map<ResolvedActionType, Double> getProbabilities() {
        Map<ResolvedActionType, Double> result = new EnumMap<>(ResolvedActionType.class);
        counts.forEach((action, count) -> {
            double smoothedActionCount = count + 1.0;
            double smoothedTotal = observations + (double) counts.size();
            double probability = smoothedActionCount / smoothedTotal;

            result.put(action, probability);
        });
        return Map.copyOf(result);
    }

    /** Marginal posterior uncertainty, not a frequentist confidence interval. */
    public Map<ResolvedActionType, Double> getStandardDeviations() {
        Map<ResolvedActionType, Double> result = new EnumMap<>(ResolvedActionType.class);
        getProbabilities().forEach((action, probability) -> {
            double varianceNumerator = probability * (1 - probability);
            double smoothedTotal = observations + (double) counts.size();
            double variance = varianceNumerator / (smoothedTotal + 1.0);
            double standardDeviation = Math.sqrt(variance);

            result.put(action, standardDeviation);
        });
        return Map.copyOf(result);
    }

    public double getEvidenceWeight() {
        return observations / (observations + (double) counts.size());
    }
}
