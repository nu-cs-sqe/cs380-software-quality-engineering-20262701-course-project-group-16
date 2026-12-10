package domain.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Public contribution layers and refunds; retains no cards, deck or game snapshot. */
public final class PotLayout {
    private final List<Layer> layers;
    private final Map<String, Long> refunds;

    private PotLayout(List<Layer> layers, Map<String, Long> refunds) {
        this.layers = List.copyOf(layers);
        this.refunds = Map.copyOf(refunds);
    }

    public static PotLayout from(GameState state) {
        return contributionLayers(state.getPlayerStates());
    }

    private static PotLayout contributionLayers(List<PlayerState> players) {
        List<Layer> layers = new ArrayList<>();
        Map<String, Long> refunds = zeroRefunds(players);
        List<Long> levels = players.stream().map(PlayerState::getHandContribution)
                .filter(amount -> amount > 0).distinct().sorted().collect(Collectors.toList());
        long previousLevel = 0;
        for (long level : levels) {
            List<PlayerState> contributors = players.stream()
                    .filter(player -> player.getHandContribution() >= level)
                    .collect(Collectors.toList());
            long chipsPerContributor = level - previousLevel;
            int contributorCount = contributors.size();
            long layerChips = Math.multiplyExact(chipsPerContributor, contributorCount);
            if (contributorCount == 1) {
                String playerId = contributors.get(0).getPlayer().getId();
                long updatedRefund = Math.addExact(refunds.get(playerId), layerChips);
                refunds.put(playerId, updatedRefund);
            } else {
                Set<String> eligibleIds = participatingIds(contributors);
                addAwardableLayer(layers, layerChips, eligibleIds, players);
            }
            previousLevel = level;
        }
        return new PotLayout(layers, refunds);
    }

    private static Map<String, Long> zeroRefunds(List<PlayerState> players) {
        Map<String, Long> amounts = new LinkedHashMap<>();
        players.forEach(player -> amounts.put(player.getPlayer().getId(), 0L));
        return amounts;
    }

    private static Set<String> participatingIds(List<PlayerState> players) {
        return players.stream().filter(PlayerState::isParticipating)
                .map(player -> player.getPlayer().getId()).collect(Collectors.toSet());
    }

    private static void addAwardableLayer(List<Layer> layers, long amount,
            Set<String> eligible, List<PlayerState> players) {
        if (eligible.isEmpty() || continuesSamePot(layers, eligible)) {
            mergeIntoLowerPot(layers, amount, players);
        } else {
            layers.add(new Layer(amount, eligible));
        }
    }

    private static boolean continuesSamePot(List<Layer> layers, Set<String> eligible) {
        return !layers.isEmpty() && layers.get(layers.size() - 1).getEligiblePlayers()
                .equals(eligible);
    }

    private static void mergeIntoLowerPot(List<Layer> layers, long amount,
            List<PlayerState> players) {
        if (layers.isEmpty()) {
            Set<String> remaining = participatingIds(players);
            if (remaining.isEmpty()) {
                throw new IllegalStateException("A pot requires a remaining player.");
            }
            layers.add(new Layer(amount, remaining));
            return;
        }
        int lowerIndex = layers.size() - 1;
        Layer lower = layers.get(lowerIndex);
        long combinedChips = Math.addExact(lower.getAmount(), amount);
        layers.set(lowerIndex, new Layer(combinedChips, lower.getEligiblePlayers()));
    }

    public List<Layer> getLayers() { return layers; }
    public Map<String, Long> getRefunds() { return refunds; }

    /** Awardable pot slice; a unique-contributor layer is represented only as a refund. */
    public static final class Layer {
        private final long amount;
        private final Set<String> eligible;

        private Layer(long amount, Set<String> eligible) {
            this.amount = amount;
            this.eligible = Set.copyOf(eligible);
        }

        public long getAmount() { return amount; }
        public Set<String> getEligiblePlayers() { return eligible; }
    }
}
