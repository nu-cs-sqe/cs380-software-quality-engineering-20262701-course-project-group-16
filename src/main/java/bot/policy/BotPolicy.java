package bot.policy;

import bot.learning.OpponentBeliefs;
import bot.learning.TendencyEstimate;
import domain.model.ActionType;
import domain.model.LegalActions;
import domain.model.PlayerView;
import java.util.EnumMap;
import java.util.Map;
import java.util.OptionalLong;

/** Bounded heuristic over estimated pot shares and authoritative options. */
public final class BotPolicy {
    private static final double MIXING_MARGIN = 0.05;
    private static final double POSITION_CALL_BONUS = 0.01;
    private static final double POSITION_VALUE_BONUS = 0.04;
    private static final double OPPONENT_PRESSURE = 0.06;
    private static final double CALL_COMMITMENT = 0.02;
    private static final double VALUE_MARGIN = 0.08;
    private static final double AGGRESSION_WEIGHT = 0.5;
    private static final double WAGER_COMMITMENT = 0.4;

    public ActionDistribution distribution(PolicyRequest request, BotPersonality personality) {
        double pressure = opponentPressure(request);
        Map<ActionType, Double> weights = passiveWeights(request, personality, pressure);
        OptionalLong target = addWager(request, personality, pressure, weights);
        return new ActionDistribution(request.getHero().getId(), weights, target);
    }

    private Map<ActionType, Double> passiveWeights(PolicyRequest request,
            BotPersonality personality, double pressure) {
        Map<ActionType, Double> weights = new EnumMap<>(ActionType.class);
        long grossCallCost = request.getLegalActions().getCallCost();
        if (grossCallCost == 0) {
            weights.put(ActionType.CHECK, 1.0);
        } else if (request.getCallValue().riskedChips(grossCallCost) == 0) {
            weights.put(ActionType.CALL, 1.0);
        } else {
            addPaidCallOrFoldWeights(request, personality, pressure, weights);
        }
        return weights;
    }

    private void addPaidCallOrFoldWeights(PolicyRequest request, BotPersonality personality,
            double pressure, Map<ActionType, Double> weights) {
        double equity = request.getCallValue().getEquity();
        // These are heuristic endpoints. A finite sample does not prove a river outcome.
        if (equity == 0 || equity == 1) {
            weights.put(equity == 0 ? ActionType.FOLD : ActionType.CALL, 1.0);
        } else {
            double edge = callEdge(request, personality, pressure);
            addPositive(weights, ActionType.CALL, edge + MIXING_MARGIN);
            addPositive(weights, ActionType.FOLD, MIXING_MARGIN - edge);
        }
    }

    private double callEdge(PolicyRequest request, BotPersonality personality,
            double pressure) {
        long cost = request.getLegalActions().getCallCost();
        long chipsAtRisk = request.getCallValue().riskedChips(cost);
        double commitment = chipsAtRisk / (double) request.getHero().getChipStack();
        double equityEdge = request.getCallValue().getEquity() - breakEvenCallEquity(request);
        double personalityAdjustedEdge = equityEdge + personality.equityBias();
        double positionAdjustedEdge =
                personalityAdjustedEdge + (request.isInPosition() ? POSITION_CALL_BONUS : 0);
        return positionAdjustedEdge - OPPONENT_PRESSURE * pressure - CALL_COMMITMENT * commitment;
    }

    private double breakEvenCallEquity(PolicyRequest request) {
        CallValue call = request.getCallValue();
        long cost = request.getLegalActions().getCallCost();
        return call.breakEvenEquity(cost).orElse(0);
    }

    private double opponentPressure(PolicyRequest request) {
        return request.getActiveOpponents().stream()
                .mapToDouble(opponent -> pressureFor(request, opponent)).average().orElse(0);
    }

    private double pressureFor(PolicyRequest request, PlayerView opponent) {
        if (!request.getOpponents().containsKey(opponent.getId())) {
            return 0;
        }
        OpponentBeliefs beliefs = request.getOpponents().get(opponent.getId());
        TendencyEstimate aggression = beliefs.getAggressionEstimate(request.getStreet());
        double excessAggression = aggression.getProbability() - 0.5;
        return excessAggression * aggression.getEvidenceWeight();
    }

    private OptionalLong addWager(PolicyRequest request, BotPersonality personality,
            double pressure, Map<ActionType, Double> weights) {
        if (request.getLegalActions().getWager().isEmpty()
                || request.getCallValue().getEquity() < breakEvenCallEquity(request)) {
            return OptionalLong.empty();
        }
        LegalActions.Wager limits = request.getLegalActions().getWager().orElseThrow();
        long target = wagerTarget(request, personality, limits);
        double weight = wagerWeight(request, personality, pressure, target);
        addPositive(weights, limits.getType(), weight);
        return weight > 0 ? OptionalLong.of(target) : OptionalLong.empty();
    }

    private double wagerWeight(PolicyRequest request, BotPersonality personality,
            double pressure, long target) {
        double strength = valueBetStrength(request, personality, pressure);
        long additionalWagerChips = target - request.getHero().getRoundContribution();
        long availableStack = request.getHero().getChipStack();
        double commitment = additionalWagerChips / (double) availableStack;
        double aggression = Math.max(0, strength) * AGGRESSION_WEIGHT
                * personality.aggressionScale();
        double stackDiscount = 1 - WAGER_COMMITMENT * commitment;
        return aggression * stackDiscount;
    }

    private double valueBetStrength(PolicyRequest request, BotPersonality personality,
            double pressure) {
        double equity = request.getCallValue().getEquity();
        double equalShare = 1.0 / request.getParticipantCount();
        double valueEdge = equity - equalShare - VALUE_MARGIN;
        double adjustedEdge = valueEdge + personality.equityBias();
        double positionBonus = request.isInPosition() ? POSITION_VALUE_BONUS : 0;
        return adjustedEdge + positionBonus - OPPONENT_PRESSURE * pressure;
    }

    private long wagerTarget(PolicyRequest request, BotPersonality personality,
            LegalActions.Wager limits) {
        if (limits.getShortAllInTarget().isPresent()) {
            return limits.getShortAllInTarget().getAsLong();
        }
        long calledRoundTotal = request.getHero().getRoundContribution()
                + request.getLegalActions().getCallCost();
        long remainingRaiseCapacity = limits.getMaximumTarget() - calledRoundTotal;
        long desiredRaiseIncrement = Math.round(request.getCallValue().getEligiblePotAfterCall()
                * personality.potFraction());
        long cappedRaiseIncrement = Math.min(remainingRaiseCapacity, desiredRaiseIncrement);
        long target = calledRoundTotal + cappedRaiseIncrement;
        return Math.max(limits.getMinimumFullTarget().orElseThrow(), target);
    }

    private void addPositive(Map<ActionType, Double> weights, ActionType type,
            double weight) {
        if (weight > 0) {
            weights.put(type, weight);
        }
    }
}
