package bot.policy;

import domain.model.ActionRequest;
import domain.model.ActionType;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.stream.DoubleStream;

/** Immutable normalized policy; sampling is pure and uses explicit enum order. */
public final class ActionDistribution {
    private static final String INVALID_WEIGHTS =
            "Use an identity and finite positive action weights.";
    private final String playerId;
    private final Map<ActionType, Double> probabilities;
    private final List<ActionType> order;
    private final OptionalLong target;

    ActionDistribution(String playerId, Map<ActionType, Double> weights, OptionalLong target) {
        requireIdentityAndWeights(playerId, weights);
        requireTarget(weights, target);
        this.playerId = playerId;
        Map<ActionType, Double> normalized = normalize(weights);
        probabilities = Map.copyOf(normalized);
        order = samplingOrder(weights);
        this.target = target;
    }

    private void requireIdentityAndWeights(String id, Map<ActionType, Double> weights) {
        if (id.isBlank() || weights.isEmpty()) {
            throw new IllegalArgumentException(INVALID_WEIGHTS);
        }
        if (hasInvalidWeight(weights)) {
            throw new IllegalArgumentException(INVALID_WEIGHTS);
        }
    }

    private boolean hasInvalidWeight(Map<ActionType, Double> weights) {
        for (double weight : weights.values()) {
            if (isInvalidWeight(weight)) {
                return true;
            }
        }
        return false;
    }

    private boolean isInvalidWeight(double weight) {
        if (!Double.isFinite(weight)) {
            return true;
        }
        return weight <= 0;
    }

    private void requireTarget(Map<ActionType, Double> weights, OptionalLong target) {
        if (!targetMatchesWagers(weights, target)) {
            throw new IllegalArgumentException("One positive target is required only for a wager.");
        }
    }

    private boolean targetMatchesWagers(Map<ActionType, Double> weights, OptionalLong target) {
        boolean hasBet = weights.containsKey(ActionType.BET);
        boolean hasRaise = weights.containsKey(ActionType.RAISE);
        if (hasBet && hasRaise) {
            return false;
        }

        boolean hasWager = hasBet || hasRaise;
        if (hasWager != target.isPresent()) {
            return false;
        }
        if (!hasWager) {
            return true;
        }
        return target.getAsLong() > 0;
    }

    private Map<ActionType, Double> normalize(Map<ActionType, Double> weights) {
        // Preserve the compensated floating-point sum used for normalization.
        Collection<Double> actionWeights = weights.values();
        DoubleStream numericWeights = actionWeights.stream().mapToDouble(Double::doubleValue);
        double totalWeight = numericWeights.sum();
        Map<ActionType, Double> normalized = new EnumMap<>(ActionType.class);
        for (Map.Entry<ActionType, Double> entry : weights.entrySet()) {
            ActionType action = entry.getKey();
            double weight = entry.getValue();
            double probability = weight / totalWeight;
            normalized.put(action, probability);
        }
        requirePositiveProbabilities(normalized);
        return normalized;
    }

    private void requirePositiveProbabilities(Map<ActionType, Double> normalized) {
        for (double probability : normalized.values()) {
            if (probability == 0) {
                throw new IllegalArgumentException(
                        "Weights cannot be normalized to positive probabilities.");
            }
        }
    }

    private List<ActionType> samplingOrder(Map<ActionType, Double> weights) {
        List<ActionType> actions = new ArrayList<>(weights.keySet());
        actions.sort(Comparator.naturalOrder());
        return List.copyOf(actions);
    }

    public Map<ActionType, Double> getProbabilities() { return probabilities; }

    /** Uses half-open probability intervals; the last option absorbs floating-point residue. */
    public ActionRequest sample(double quantile) {
        if (!Double.isFinite(quantile) || quantile < 0 || quantile >= 1) {
            throw new IllegalArgumentException("Supply a finite random quantile in [0,1).");
        }
        ActionType selected = order.get(0);
        double remaining = quantile;
        for (ActionType type : order) {
            selected = type;
            double actionProbability = probabilities.get(type);
            remaining -= actionProbability;
            if (remaining < 0) {
                break;
            }
        }
        return request(selected);
    }

    private ActionRequest request(ActionType type) {
        if (type == ActionType.BET || type == ActionType.RAISE) {
            long wagerTarget = target.orElseThrow();
            return new ActionRequest(playerId, type, wagerTarget);
        }
        return new ActionRequest(playerId, type);
    }
}
