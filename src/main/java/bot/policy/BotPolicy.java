package bot.policy;

import bot.learning.OpponentBeliefs;
import bot.learning.TendencyEstimate;
import domain.model.ActionType;
import domain.model.LegalActions;
import domain.model.PlayerView;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalLong;
import java.util.stream.DoubleStream;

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
        OptionalLong selectedWagerTarget = OptionalLong.empty();
        Optional<LegalActions.Wager> supportedWager = wagerWithSufficientEquity(request);
        if (supportedWager.isPresent()) {
            LegalActions.Wager limits = supportedWager.orElseThrow();
            long target = wagerTarget(request, personality, limits);
            double weight = wagerWeight(request, personality, pressure, target);
            if (weight > 0) {
                ActionType action = limits.getType();
                weights.put(action, weight);
                selectedWagerTarget = OptionalLong.of(target);
            }
        }
        PlayerView bot = request.getHero();
        String botId = bot.getId();
        return new ActionDistribution(botId, weights, selectedWagerTarget);
    }

    private Map<ActionType, Double> passiveWeights(PolicyRequest request,
            BotPersonality personality, double pressure) {
        LegalActions legal = request.getLegalActions();
        long grossCallCost = legal.getCallCost();
        if (grossCallCost == 0) {
            return singleWeight(ActionType.CHECK);
        }
        CallValue call = request.getCallValue();
        long chipsAtRisk = call.riskedChips(grossCallCost);
        if (chipsAtRisk == 0) {
            return singleWeight(ActionType.CALL);
        }
        return paidCallOrFoldWeights(request, personality, pressure);
    }

    private Map<ActionType, Double> paidCallOrFoldWeights(PolicyRequest request,
            BotPersonality personality, double pressure) {
        double equity = request.getCallValue().getEquity();
        // These are heuristic endpoints. A finite sample does not prove a river outcome.
        if (equity == 0) {
            return singleWeight(ActionType.FOLD);
        }
        if (equity == 1) {
            return singleWeight(ActionType.CALL);
        }

        double edge = callEdge(request, personality, pressure);
        double callWeight = edge + MIXING_MARGIN;
        double foldWeight = MIXING_MARGIN - edge;
        Map<ActionType, Double> weights = new EnumMap<>(ActionType.class);
        addPositive(weights, ActionType.CALL, callWeight);
        addPositive(weights, ActionType.FOLD, foldWeight);
        return weights;
    }

    private Map<ActionType, Double> singleWeight(ActionType action) {
        Map<ActionType, Double> weights = new EnumMap<>(ActionType.class);
        weights.put(action, 1.0);
        return weights;
    }

    private double callEdge(PolicyRequest request, BotPersonality personality,
            double pressure) {
        LegalActions legal = request.getLegalActions();
        long cost = legal.getCallCost();
        CallValue call = request.getCallValue();
        long chipsAtRisk = call.riskedChips(cost);
        PlayerView hero = request.getHero();
        long remainingStack = hero.getChipStack();
        double commitment = chipsAtRisk / (double) remainingStack;
        double equity = call.getEquity();
        double breakEvenEquity = breakEvenCallEquity(request);
        double equityEdge = equity - breakEvenEquity;
        double personalityAdjustedEdge = equityEdge + personality.equityBias();
        double positionBonus = request.isInPosition() ? POSITION_CALL_BONUS : 0;
        double positionAdjustedEdge = personalityAdjustedEdge + positionBonus;
        double pressurePenalty = OPPONENT_PRESSURE * pressure;
        double pressureAdjustedEdge = positionAdjustedEdge - pressurePenalty;
        double commitmentPenalty = CALL_COMMITMENT * commitment;
        return pressureAdjustedEdge - commitmentPenalty;
    }

    private double breakEvenCallEquity(PolicyRequest request) {
        CallValue call = request.getCallValue();
        LegalActions legal = request.getLegalActions();
        long cost = legal.getCallCost();
        OptionalDouble breakEven = call.breakEvenEquity(cost);
        return breakEven.orElse(0);
    }

    private double opponentPressure(PolicyRequest request) {
        List<PlayerView> activeOpponents = request.getActiveOpponents();
        DoubleStream pressures = activeOpponents.stream()
                .mapToDouble(opponent -> pressureFor(request, opponent));
        OptionalDouble meanPressure = pressures.average();
        return meanPressure.orElse(0);
    }

    private double pressureFor(PolicyRequest request, PlayerView opponent) {
        Map<String, OpponentBeliefs> beliefsByOpponentId = request.getOpponents();
        String opponentId = opponent.getId();
        if (!beliefsByOpponentId.containsKey(opponentId)) {
            return 0;
        }
        OpponentBeliefs beliefs = beliefsByOpponentId.get(opponentId);
        TendencyEstimate aggression = beliefs.getAggressionEstimate(request.getStreet());
        double aggressionProbability = aggression.getProbability();
        double excessAggression = aggressionProbability - 0.5;
        double evidenceWeight = aggression.getEvidenceWeight();
        return excessAggression * evidenceWeight;
    }

    private Optional<LegalActions.Wager> wagerWithSufficientEquity(PolicyRequest request) {
        Optional<LegalActions.Wager> legalWager = request.getLegalActions().getWager();
        if (legalWager.isEmpty()) {
            return legalWager;
        }
        double equity = request.getCallValue().getEquity();
        double breakEvenEquity = breakEvenCallEquity(request);
        return equity < breakEvenEquity ? Optional.empty() : legalWager;
    }

    private double wagerWeight(PolicyRequest request, BotPersonality personality,
            double pressure, long target) {
        double strength = valueBetStrength(request, personality, pressure);
        PlayerView hero = request.getHero();
        long roundContribution = hero.getRoundContribution();
        long additionalWagerChips = target - roundContribution;
        long availableStack = hero.getChipStack();
        double commitment = additionalWagerChips / (double) availableStack;
        double positiveStrength = Math.max(0, strength);
        double baseAggression = positiveStrength * AGGRESSION_WEIGHT;
        double adjustedAggression = baseAggression * personality.aggressionScale();
        double commitmentPenalty = WAGER_COMMITMENT * commitment;
        double stackDiscount = 1 - commitmentPenalty;
        return adjustedAggression * stackDiscount;
    }

    private double valueBetStrength(PolicyRequest request, BotPersonality personality,
            double pressure) {
        CallValue call = request.getCallValue();
        double equity = call.getEquity();
        int participants = request.getParticipantCount();
        double equalShare = 1.0 / participants;
        double edgeAboveEqualShare = equity - equalShare;
        double valueEdge = edgeAboveEqualShare - VALUE_MARGIN;
        double personalityAdjustedEdge = valueEdge + personality.equityBias();
        double positionBonus = request.isInPosition() ? POSITION_VALUE_BONUS : 0;
        double positionAdjustedEdge = personalityAdjustedEdge + positionBonus;
        double pressurePenalty = OPPONENT_PRESSURE * pressure;
        return positionAdjustedEdge - pressurePenalty;
    }

    private long wagerTarget(PolicyRequest request, BotPersonality personality,
            LegalActions.Wager limits) {
        OptionalLong shortAllIn = limits.getShortAllInTarget();
        if (shortAllIn.isPresent()) {
            return shortAllIn.getAsLong();
        }
        PlayerView hero = request.getHero();
        long roundContribution = hero.getRoundContribution();
        LegalActions legal = request.getLegalActions();
        long callCost = legal.getCallCost();
        long calledRoundTotal = roundContribution + callCost;
        long allInTarget = limits.getMaximumTarget();
        long remainingRaiseCapacity = allInTarget - calledRoundTotal;
        CallValue call = request.getCallValue();
        long eligiblePot = call.getEligiblePotAfterCall();
        double unroundedRaiseIncrement = eligiblePot * personality.potFraction();
        long desiredRaiseIncrement = Math.round(unroundedRaiseIncrement);
        long cappedRaiseIncrement = Math.min(remainingRaiseCapacity, desiredRaiseIncrement);
        long target = calledRoundTotal + cappedRaiseIncrement;
        long minimumFullTarget = limits.getMinimumFullTarget().orElseThrow();
        return Math.max(minimumFullTarget, target);
    }

    private void addPositive(Map<ActionType, Double> weights, ActionType type,
            double weight) {
        if (weight > 0) {
            weights.put(type, weight);
        }
    }
}
